# Operación y despliegue de NEGOCIAR

Java 21 y Spring Boot 4.1.1 con MVC, Thymeleaf, Spring Security, JPA y PostgreSQL. La configuración normal usa PostgreSQL persistente, migraciones Flyway y validación del esquema. H2 se reserva a las pruebas automatizadas.

## Arranque

Define `DB_URL` (URL JDBC PostgreSQL), `DB_USERNAME`, `DB_PASSWORD`, un `JWT_SECRET` privado aleatorio de al menos 32 bytes y `METRICS_SCRAPE_TOKEN` (token Bearer aleatorio de al menos 32 caracteres para `/actuator/prometheus`). En una base vacía, define también `INITIAL_ADMIN_PASSWORD` e `INITIAL_OPERATOR_PASSWORD`: mínimo 12 caracteres, complejidad y máximo 72 bytes UTF-8. No hay claves predeterminadas. El puerto usa `PORT` o 8080.

Ejecuta `./mvnw verify` en Linux o `.\mvnw.cmd verify` en Windows y después `java -jar target/negociar-0.0.1-SNAPSHOT.jar`.

Flyway crea `inventario` y aplica V1 a V4. El primer arranque crea roles y las cuentas `admin@negociar.com` y `almacen@negociar.com` con las claves de entorno. Los catálogos de demostración solo se cargan al activar `app.seed.demo-data=true` sobre una base nueva de prueba.

## Permisos

| Rol | Operaciones |
| --- | --- |
| ADMIN | Catálogos, inventario, recepción/salida, solicitudes, asignación y liberación de picking, asignación de camión para despachos, ajustes, cuentas, auditoría y reportes; API inventario/distribución con JWT |
| ALMACENERO | Pickings asignados: consulta, aceptación, recogida, cierre y confirmación del despacho con el camión asignado por ADMIN |
| USUARIO | Inicio y cierre de sesión |

Las altas de cuentas requieren ADMIN. Los formularios web exigen CSRF. `/api/auth/login` emite JWT y `/api/auth/me` devuelve el perfil del propio usuario autenticado.

## Reglas de operación

### Asignación de camión y despacho

1. El ALMACENERO acepta, recoge y completa su picking. La orden pasa a **Despachos pendientes**.
2. El ADMIN abre **Asignar camión** en la orden completada. Elige un camión activo con capacidad para el peso de las unidades reservadas. Puede cambiarlo mientras el despacho siga pendiente.
3. El ALMACENERO asignado abre el detalle, verifica la placa e indica la dirección. En **Confirmar despacho**, el servidor verifica la asignación, el estado y la capacidad antes de descontar el inventario. Si la asignación cambió desde que abrió el formulario, el operador debe revisar la nueva placa y confirmar de nuevo.

La asignación utiliza la columna existente `pickings.id_camion`. Las órdenes completadas sin camión necesitan asignación del ADMIN antes de despacharse. La asignación por sí sola conserva el stock y las reservas.

Las entradas/salidas requieren referencia de hasta 100 caracteres. Repetir tipo, actor y referencia con los mismos datos devuelve el movimiento existente. Reutilizar la referencia con datos diferentes se rechaza. Los documentos históricos sin clave de idempotencia se conservan, sin tratarlos como peticiones nuevas.

Fecha operativa: `America/Lima`. Los lotes que vencen hoy o antes quedan excluidos de recepción, FEFO, reserva y despacho. El código de lote admite 80 caracteres. La recepción exige proveedor y asociación producto-proveedor activos. La presentación no puede cambiar con cualquier lote histórico, incluso inactivo. Disponible = físico − reservado.

Un ADMIN solicita el ajuste sin modificar stock y otro ADMIN lo aprueba desde su sesión. Se conserva el saldo físico y reservado del conteo y se rechaza la aprobación si cambió. La aprobación se aplica una sola vez bajo transacción.

Una ubicación con saldo físico o reservas activas no puede desactivarse. La desactivación se coordina con los movimientos en curso: si una recepción ya comenzó, debe terminar antes de evaluar la baja. Las entradas, las reservas nuevas y los ajustes que aumentan stock requieren una ubicación activa. Liberar compromisos o reducir saldos históricos conserva las validaciones de físico y reservado.

## Instalación existente

Respalda la base y verifica en una copia que el esquema existente coincide con V1 antes de establecer explícitamente una línea base Flyway en versión 1. Después aplica V2 a V4. `baseline-on-migrate` está desactivado para evitar aceptar un esquema desconocido. V1 no debe ejecutarse sobre tablas operativas existentes.

`db/manual` conserva scripts incrementales de referencia. Para una instalación nueva usa únicamente `db/migration`; no combines ambos recorridos sobre la misma base.

## Despliegue y monitoreo

### Render

- **Cuenta Render 1 (Aplicación y Datos):** `render.yaml` despliega `negociar-db` (PostgreSQL 17) y `negociar-web` (`https://negociar-web.onrender.com/login`, healthcheck `/actuator/health`, métricas `/actuator/prometheus` protegidas con `Authorization: Bearer <METRICS_SCRAPE_TOKEN>`).
- **Cuenta Render 2 (Monitoreo):** `infra/monitoring-cloud/render.yaml` (`infra/monitoring-cloud/Dockerfile`) despliega `negociar-monitor` (`https://negociar-monitor.onrender.com/`) con NGINX + Grafana 11.3.0 (`/`) + Prometheus v2.55.1 interno en `127.0.0.1:9090/prometheus` (los prefijos públicos `/prometheus` y `/prometheus/` devuelven `404`, scrape HTTPS autenticado cada 15s a `negociar-web.onrender.com` y reglas `MON01`–`MON07`).
Las direcciones anteriores corresponden a la instalación documentada. Revisa los paneles del proveedor y los resultados de Actions para conocer su estado. El archivo de despliegue configura una instancia de la aplicación; las dos réplicas descritas abajo pertenecen a Docker Compose.

Las credenciales y tokens sensibles (`INITIAL_ADMIN_PASSWORD`, `INITIAL_OPERATOR_PASSWORD`, `GRAFANA_ADMIN_PASSWORD`, `METRICS_SCRAPE_TOKEN`) se configuran fuera del repositorio mediante variables privadas del proveedor (`sync: false`) y `APP_SEED_DEMO_DATA` permanece en `"false"` por defecto.

### Docker Compose

`docker-compose.yml` orquesta la topología completa en red privada `negociar_net`:
- `postgres`: PostgreSQL 17 con volumen persistente `pgdata` y healthcheck `pg_isready`.
- `app1` y `app2`: dos réplicas de la aplicación construida con `Dockerfile` multi-stage no-root (`USER 10001:10001`) y `HEALTHCHECK` sobre `/actuator/health`.
- `nginx`: balanceador inverso en el puerto `8080` (`infra/nginx/nginx.conf`) con `ip_hash` para afinidad de sesión web, failover automático y bloqueo externo de `/actuator/prometheus`.
- `prometheus`: recolección autenticada cada 15s de `/actuator/prometheus` usando `METRICS_SCRAPE_TOKEN` (`/run/secrets/metrics_token`), puerto expuesto solo en loopback (`127.0.0.1:9090`) y reglas `MON01–MON07` (`infra/monitoring/alert_rules.yml`).
- `grafana`: datasource Prometheus y dashboard aprovisionado automáticamente (`infra/monitoring/grafana/dashboards/negociar-overview.json`) en el puerto `3000`.

Ambas réplicas comparten una sola base PostgreSQL. Esta configuración permite repartir solicitudes, pero la base y el host siguen siendo puntos únicos de fallo. La afinidad de NGINX no replica las sesiones entre instancias.

### Registros y métricas

Spring Boot 4 emite logs estructurados JSON formato ECS en consola y en `logs/negociar.log` (configurado con `logging.structured.format.*=ecs`), correlacionados con `RequestCorrelationFilter` mediante `X-Request-Id` y campos MDC (`requestId`, `traceId`). `NegociarMetrics` registra contadores Micrometer para logins JWT (`negociar.auth.login.total`), movimientos confirmados (`negociar.movimientos.total`), ajustes (`negociar.ajustes.total`) y pickings despachados (`negociar.pickings.despachados.total`).

## Respaldos y recuperación

`scripts/backup-321.sh` y `scripts/backup-321.ps1` generan un respaldo PostgreSQL en formato personalizado y su checksum SHA-256. Guardan copias en `backups/local` y `backups/offsite`, con retención predeterminada de siete días. La copia a S3 requiere `BACKUP_OFFSITE_S3_URI` y AWS CLI configurado. Dos carpetas en el mismo disco no constituyen por sí solas una estrategia 3-2-1: hace falta almacenamiento independiente y una copia fuera del sitio.

Desde la raíz del repositorio, en Bash:

```sh
bash scripts/backup-321.sh
bash scripts/restore-verify.sh backups/local/negociar_FECHA.dump
```

En Windows, los equivalentes son `scripts/backup-321.ps1` y `scripts/restore-verify.ps1 -DumpFile RUTA`. Necesitas el contenedor `negociar-postgres` activo o las herramientas cliente de PostgreSQL y una conexión configurada.

La prueba de restauración usa la base temporal `negociar_restore_test`, que elimina y vuelve a crear. Comprueba el checksum cuando está disponible, muestra conteos y saldos inválidos y registra el tiempo de recuperación en segundos (RTO). Revisa esos resultados antes de dar por válido el respaldo; no uses ese nombre para una base con datos que deban conservarse.

## GitHub Actions

Configura estas variables y secretos en el repositorio:

| Tipo | Nombre | Uso |
| --- | --- | --- |
| Variable | `CLOUD_HEALTH_URL` | URL completa del estado de la aplicación |
| Variable | `MONITOR_HEALTH_URL` | URL completa del estado del monitoreo, por ejemplo `https://negociar-monitor.onrender.com/healthz` |
| Secreto | `CLOUD_DB_EXTERNAL_URL` | URI externa de PostgreSQL para el respaldo en la nube |
| Secreto | `BACKUP_ENCRYPTION_PASSPHRASE` | Frase aleatoria (>=32 caracteres) para cifrar con GPG AES-256 los respaldos cloud |
| Secreto | `RECOVERY_ADMIN_PASSWORD` | Clave ADMIN vigente en el respaldo; permite aceptar la aplicación recuperada en el ensayo aislado |
| Secreto | `RENDER_DEPLOY_HOOK_URL` | Hook privado de la aplicación Render |
| Secreto | `RENDER_MONITOR_DEPLOY_HOOK_URL` | Hook privado del monitor en la segunda cuenta |

`keepalive.yml` consulta los endpoints cada diez minutos cuando las variables están definidas. Las ejecuciones programadas dependen de GitHub Actions; no garantizan disponibilidad continua.

`backup-cloud.yml` programa un respaldo cada doce horas, a las 04:00 y 16:00 UTC y permite ejecución manual. Exporta el esquema `inventario`, valida el archivo, restaura en PostgreSQL 17 aislado comprobando conteos y saldos de stock, cifra la copia con GPG AES-256 (`BACKUP_ENCRYPTION_PASSPHRASE`), verifica bit a bit que el descifrado coincide con el original y publica el volcado `.gpg`, su huella SHA-256 y los informes de verificación durante 30 días como artefacto de Actions.
La validación admite tablas vacías: comprueba que el esquema se pueda consultar y rechaza saldos negativos o reservas mayores al saldo físico. No exige productos ni existencias de demostración.

Para recuperar un archivo ya publicado, ejecuta `restore-cloud.yml` desde Actions e indica el ID de la ejecución de respaldo. Descarga su artefacto, verifica SHA-256, descifra y restaura el SQL en PostgreSQL 17 aislado dentro del runner cloud. Arranca la aplicación contra esa copia y exige salud, identificación de instancia, login ADMIN, perfil y consulta de inventario. Publica `resultado-recuperacion` sin datos de usuarios, JWT ni filas de inventario; no se conecta a la base de operación.

El informe distingue `restauracion_segundos` (SQL e invariantes) de `recuperacion_servicio_segundos` (desde la declaración del ensayo: descarga, preparación de imagen, verificación del archivo, descifrado, restauración, arranque y aceptación). Este último se compara con el objetivo RTO de cuatro horas. El cronómetro comienza antes de descargar el artefacto y construir la imagen; sigue siendo un ensayo aislado y no una interrupción real de Render. También registra la fecha de la copia y su antigüedad frente al objetivo RPO de 24 horas. Recuperar una copia antigua puede ser válido para un ensayo histórico, pero no demuestra cumplir el RPO actual. Una programación cada doce horas tampoco garantiza por sí sola ese cumplimiento: deben revisarse las fechas reales de las copias terminadas.

La misma recuperación puede ejecutarse en un host cloud con Python 3, Docker y GPG mediante `python3 scripts/cloud_database.py restore RUTA.sql.gz.gpg`. Requiere el archivo `.sha256` contiguo, `BACKUP_ENCRYPTION_PASSPHRASE` y `RESTORE_DATABASE_URL`. El destino debe estar vacío. `PGSSLMODE` usa `require` por defecto; el workflow aislado usa `disable` exclusivamente para su servicio interno de prueba.

`cloud-tools.yml`, invocado por CI y disponible manualmente en Actions, levanta la topología existente de PostgreSQL, app1, app2 y NGINX en el runner cloud con claves sintéticas. Identifica la instancia que responde, inicia sesión, detiene esa instancia y exige que la otra entregue salud, un nuevo login y el inventario. Publica `evidencia-conmutacion` y elimina únicamente los contenedores y volúmenes desechables del ensayo. Una respuesta de NGINX `/healthz` por sí sola no sirve como prueba de recuperación: se consulta la aplicación. La sesión web no se replica; el ensayo verifica un nuevo acceso. PostgreSQL, NGINX y el host siguen siendo SPOF de esta topología. El ensayo no detiene ni amplía los servicios productivos de Render.

El monitor cloud comprueba Grafana y Prometheus en cada solicitud a `/healthz`, devuelve HTTP 503 si alguno no está disponible y supervisa ambos procesos. Si un proceso termina o no se completa el arranque, el contenedor sale con error para que Render lo detecte. Las alertas permanecen visibles en Grafana; no se añade ningún canal externo de notificación.

### Compilación, pruebas y publicación

`.github/workflows/verify.yml` ejecuta pruebas automatizadas sobre H2 y PostgreSQL 17 desde base vacía (Flyway V1–V4), validación de `docker compose config -q`, detección de secretos (Gitleaks), revisión de dependencias en PR y el job `docker-cd` que construye y publica la imagen en `ghcr.io` al hacer `push` en `main` y despliega ambos servicios con sus hooks privados. La suite automatizada verifica seguridad, observabilidad, inventario, distribución, CSV, ajustes e idempotencia sobre datos sintéticos; la validación de contenedores en ejecución y métricas de producción requiere levantar el stack Docker/PostgreSQL en un host con Docker Engine.


## Evidencias de la revisión del 7 de diciembre

La revisión contrasta las observaciones CP02/CP03 (transacciones), CP04 (permisos), CP07 (rollback), CP08/CP09/CP10 (picking, reservas y despacho) y CP11 (ajuste con otro aprobador). Las pruebas de `ObservacionesDocenteTest`, `WebSecurityTest`, `UbicacionConcurrenciaTest` y `ExistenciaServiceTest` cubren esas reglas. El ZIP de asignación de camión se integró en `a974cd1`, con una regresión adicional de altas consecutivas: los códigos no dependen del milisegundo y caben en las columnas existentes de 30 caracteres.

Los manifiestos usan `autoDeployTrigger: checksPass`: ambos servicios deben actualizarse después de los controles de GitHub. `/actuator/info` expone el commit de Render para contrastar el código publicado con el ejecutado; `/healthz` identifica la versión del monitor. La publicación de una imagen en GHCR no demuestra por sí sola que Render la haya desplegado.

El dashboard muestra **instancias disponibles**, no dos réplicas supuestas. Incluye una tabla de `ALERTS`: `pending` espera el tiempo de la regla y `firing` indica una alerta activa. Una tabla sin series no prueba que la aplicación esté disponible; debe contrastarse con `up`. Los umbrales operativos vigentes están en `infra/monitoring/alert_rules.yml`: MON01 indisponibilidad (CRITICAL); MON02 errores 5xx superiores al 1 % (ERROR); MON03 latencia p95 superior a 500 ms, MON04 heap mayor al 80 %, MON05 pool mayor al 85 %, MON06 fallos de acceso y MON07 bloqueos por intentos (WARNING). La operación normal se registra como INFO. Los códigos de esta configuración no deben confundirse con los escenarios propuestos MON01–MON09 de los documentos anteriores.

Los logs HTTP incorporan `event.severity`, `requestId` y `traceId`. Los errores que salen del filtro se registran como HTTP 500, incluso antes de que el contenedor construya la respuesta de error. La plantilla de incidentes de GitHub requiere entorno, versión, prioridad, reproducción y evidencia de cierre; no contiene credenciales.

La topología productiva actual sigue siendo una aplicación, una base y un monitor separado. Los respaldos cifrados en Actions y su recuperación son copias reales. El ensayo de conmutación acredita redundancia de aplicación en un entorno cloud desechable; no aporta HA permanente a Render. Las dos cuentas, por sí solas, no duplican la aplicación o la base. Para la rúbrica se documentan tanto la redundancia ensayada como los SPOF que permanecen; no se da por resuelta una conmutación productiva que no se ha observado. La captura del docente no exige una estrategia 3-2-1 ni un proveedor adicional: esos elementos de documentos anteriores no se usan como condiciones añadidas de esta revisión.

El job `docker-cd` depende de las pruebas Java, el detector de secretos y el workflow reutilizable del monitor/recuperación. Tras solicitar los dos despliegues, `verify_cloud_release.py` espera hasta quince minutos a que `/actuator/info` y `/healthz` acrediten el mismo commit de CI y ambos servicios estén saludables. Un despliegue solicitado pero no publicado deja el pipeline en error.

La evidencia funcional en nube del 7 de diciembre queda en `docs/auditoria/prueba_funcional_nube_2026-12-07.json`. Usa registros QA identificados, conserva sus movimientos y termina con físico/reservado en cero y la cuenta temporal desactivada. La matriz `observaciones_y_comprobaciones_2026-12-07.csv` separa cierre técnico, evidencia de CI, ejecución en nube y el pendiente de infraestructura; no atribuye el tiempo de importación SQL a un RTO integral. La frecuencia de respaldo se ajustó a doce horas para concordar con los documentos de continuidad.
