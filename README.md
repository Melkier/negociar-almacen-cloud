# NEGOCIAR - Almacén y distribución

Sistema para gestionar productos, proveedores, lotes, existencias y movimientos de almacén. Incluye solicitudes de distribución, picking, despacho con camiones, ajustes de inventario, usuarios y reportes.

La aplicación usa Java 21, Spring Boot 4.1.1, Thymeleaf y PostgreSQL 17. Las migraciones de la base se aplican con Flyway.

## Ejecutar con Docker

Necesitas Docker Engine con Docker Compose.

1. Copia `.env.example` a `.env` y reemplaza las contraseñas, `JWT_SECRET` y `METRICS_SCRAPE_TOKEN`.
2. Ejecuta `docker compose up -d --build` desde la raíz del repositorio.
3. Abre [el inicio de sesión](http://localhost:8080/login).

En una base vacía se crean `admin@negociar.com` y `almacen@negociar.com` con las claves indicadas en `INITIAL_ADMIN_PASSWORD` e `INITIAL_OPERATOR_PASSWORD`. Los datos de demostración se habilitan aparte con `APP_SEED_DEMO_DATA=true`.

Compose incluye PostgreSQL, dos instancias de la aplicación detrás de NGINX, [Prometheus en loopback local](http://127.0.0.1:9090) y [Grafana](http://localhost:3000). Los datos de PostgreSQL se guardan en el volumen `pgdata`.

## Compilar y ejecutar sin Docker

Necesitas un JDK 21 y una base PostgreSQL preparada para la aplicación. Define `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` y `JWT_SECRET`; para el primer arranque, define también las dos claves iniciales.

```sh
./mvnw verify
java -jar target/negociar-0.0.1-SNAPSHOT.jar
```

En Windows usa `.\mvnw.cmd verify`. Las pruebas usan H2 por defecto; la aplicación usa PostgreSQL.

## Despliegue en Render

La configuración de la aplicación y la base está en [render.yaml](render.yaml). El servicio de monitoreo tiene su propio [archivo de despliegue](infra/monitoring-cloud/render.yaml).

Direcciones documentadas para esta instalación:

| Servicio | Dirección |
| --- | --- |
| Aplicación | https://negociar-web.onrender.com/login |
| Estado de la aplicación | https://negociar-web.onrender.com/actuator/health |
| Métricas (Bearer `METRICS_SCRAPE_TOKEN`) | https://negociar-web.onrender.com/actuator/prometheus |
| Grafana | https://negociar-monitor.onrender.com/ |

Los manifiestos de Render (`render.yaml` e `infra/monitoring-cloud/render.yaml`) no almacenan contraseñas ni tokens: `INITIAL_ADMIN_PASSWORD`, `INITIAL_OPERATOR_PASSWORD`, `GRAFANA_ADMIN_PASSWORD` y `METRICS_SCRAPE_TOKEN` se configuran como variables privadas en el panel del proveedor (`sync: false`). Prometheus corre solo en loopback interno (`127.0.0.1:9090`) para Grafana; `/prometheus` y `/prometheus/` responden `404` hacia el exterior. La disponibilidad depende del despliegue y del plan contratado.

## Operación y mantenimiento

Consulta [OPERACION_Y_DESPLIEGUE.md](OPERACION_Y_DESPLIEGUE.md) para permisos, reglas de inventario, migraciones, configuración de GitHub Actions y procedimientos de respaldo y recuperación.
