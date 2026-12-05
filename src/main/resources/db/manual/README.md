# Actualizaciones manuales de instalaciones existentes

Las instalaciones nuevas usan automáticamente Flyway desde `db/migration` (V1 a V4) y después Hibernate valida el esquema. No ejecutes los scripts manuales sobre una instalación nueva creada por Flyway.

Este directorio conserva cambios incrementales para bases anteriores al versionado. Antes de usarlo, respalda la base, comprueba su estructura en una copia y consulta `OPERACION_Y_DESPLIEGUE.md`. El script de picking no crea el esquema completo. La incorporación de Flyway sobre datos existentes exige una línea base explícita y validada, no `baseline-on-migrate` automático.

## Referencia del cambio de picking y despacho

La propiedad `spring.jpa.hibernate.ddl-auto=validate` no altera tablas; las migraciones nuevas las aplica Flyway.

1. Respalda la base PostgreSQL.
2. Aplica `V20261108__picking_despacho_camiones.sql` una sola vez en la base antigua que corresponda.
3. En el catálogo, registra el peso unitario en kg de cada producto que se vaya a despachar. Los registros existentes quedan en `0` porque la migración no conoce su peso real; el despacho se bloquea hasta registrar un valor positivo.
4. Registra los camiones activos, con placa y capacidad de carga, en **Camiones**.
5. Inicia la aplicación y comprueba que Hibernate valide el esquema sin errores.

La migración también ajusta las restricciones de estado de picking, detalle de picking y solicitudes de distribución a los valores usados por la aplicación.

## Despliegue de una instalación existente

Restaura primero el esquema y los datos completos en PostgreSQL. El script anterior es incremental y no crea toda la base. Comprueba qué cambios ya están aplicados antes de ejecutarlo; después sigue la incorporación a Flyway descrita en [la guía de operación](../../../../../OPERACION_Y_DESPLIEGUE.md).

Despliega con el `Dockerfile` del repositorio. Configura `DB_URL` como URL JDBC (`jdbc:postgresql://HOST:5432/DB?sslmode=require` si el proveedor exige SSL), `DB_USERNAME`, `DB_PASSWORD`, un `JWT_SECRET` privado de al menos 32 bytes y `SESSION_COOKIE_SECURE=true` para HTTPS. El puerto se obtiene de `PORT`.

Conserva `spring.jpa.hibernate.ddl-auto=validate`: si faltan migraciones, el arranque debe fallar para que puedas corregir el esquema antes de usar la aplicación.
