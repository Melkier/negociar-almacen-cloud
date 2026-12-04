# Actualizaciones manuales de instalaciones existentes

Las instalaciones nuevas usan automáticamente Flyway desde `db/migration` (V1 a V4) y después Hibernate valida el esquema. No ejecutes los scripts manuales sobre una instalación nueva creada por Flyway.

Este directorio conserva cambios incrementales para bases anteriores al versionado. Antes de usarlo, respalda la base, comprueba su estructura en una copia y consulta `OPERACION_Y_DESPLIEGUE.md`. El script de picking no crea el esquema completo. La incorporación de Flyway sobre datos existentes exige una línea base explícita y validada, no `baseline-on-migrate` automático.

## Referencia del cambio de picking y despacho

La propiedad `spring.jpa.hibernate.ddl-auto=validate` no altera tablas; las migraciones nuevas las aplica Flyway.

1. Back up the PostgreSQL database.
2. Run `V20261108__picking_despacho_camiones.sql` once against that database.
3. In the product catalog, enter a positive unit weight in kg for every product that can be dispatched. Existing rows are initialized to `0` because their actual weights cannot be inferred; dispatch is blocked until each picked product has a valid weight.
4. Register active trucks, including their plate and load capacity, in the **Camiones** tab.
5. Start the application and verify that Hibernate schema validation succeeds.

The migration also aligns the existing picking, picking-detail, and distribution-request state constraints with the application enums.

## Render or Railway deployment

- Provision PostgreSQL and restore the complete existing database schema/data first. The SQL file above is an incremental migration; it does not create the application's full schema.
- Back up the database, then apply `V20261108__picking_despacho_camiones.sql` to the hosted database before starting the new application version.
- Deploy from the repository's `Dockerfile`. Configure `DB_URL` as a JDBC PostgreSQL URL (`jdbc:postgresql://HOST:5432/DB?sslmode=require` when the provider requires SSL), plus `DB_USERNAME` and `DB_PASSWORD`.
- Set `JWT_SECRET` to a private random value of at least 32 bytes and `SESSION_COOKIE_SECURE=true`. The hosting platform supplies `PORT`.
- Keep `spring.jpa.hibernate.ddl-auto=validate`; startup should fail rather than silently alter a production schema that is missing migrations.
