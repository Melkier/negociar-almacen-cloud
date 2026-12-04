ALTER TABLE inventario.movimientos_inventario
    ADD COLUMN clave_idempotencia varchar(64),
    ADD COLUMN huella_peticion varchar(64);
ALTER TABLE inventario.movimientos_inventario
    ADD CONSTRAINT uq_movimiento_idempotencia UNIQUE (clave_idempotencia);
