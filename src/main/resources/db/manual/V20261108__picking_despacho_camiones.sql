BEGIN;

ALTER TABLE inventario.productos
    ADD COLUMN IF NOT EXISTS peso_unitario_kg numeric(12, 3) NOT NULL DEFAULT 0;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'chk_producto_peso_unitario'
          AND conrelid = 'inventario.productos'::regclass
    ) THEN
        ALTER TABLE inventario.productos
            ADD CONSTRAINT chk_producto_peso_unitario CHECK (peso_unitario_kg >= 0);
    END IF;
END
$$;

CREATE TABLE IF NOT EXISTS inventario.camiones (
    id_camion bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo character varying(30) NOT NULL UNIQUE,
    placa character varying(20) NOT NULL UNIQUE,
    descripcion character varying(150),
    capacidad_carga_kg numeric(12, 3) NOT NULL,
    estado boolean NOT NULL DEFAULT true,
    CONSTRAINT chk_camion_capacidad CHECK (capacidad_carga_kg > 0)
);

ALTER TABLE inventario.pickings
    ADD COLUMN IF NOT EXISTS fecha_aceptacion timestamp with time zone,
    ADD COLUMN IF NOT EXISTS direccion_despacho character varying(500),
    ADD COLUMN IF NOT EXISTS peso_total_kg numeric(12, 3),
    ADD COLUMN IF NOT EXISTS id_camion bigint;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'fk_picking_camion'
          AND conrelid = 'inventario.pickings'::regclass
    ) THEN
        ALTER TABLE inventario.pickings
            ADD CONSTRAINT fk_picking_camion
            FOREIGN KEY (id_camion) REFERENCES inventario.camiones(id_camion);
    END IF;
END
$$;

ALTER TABLE inventario.pickings DROP CONSTRAINT IF EXISTS chk_picking_estado;
UPDATE inventario.pickings
SET estado = 'EN_PROCESO'
WHERE estado = 'EN_PREPARACION';
ALTER TABLE inventario.pickings
    ADD CONSTRAINT chk_picking_estado CHECK (
        estado IN ('PENDIENTE', 'ACEPTADO', 'EN_PROCESO', 'COMPLETADO',
                   'CONFIRMADO', 'DESPACHADO_PARCIAL', 'CANCELADO')
    );

ALTER TABLE inventario.detalle_picking DROP CONSTRAINT IF EXISTS chk_detalle_picking_estado;
UPDATE inventario.detalle_picking
SET estado = 'INCOMPLETO'
WHERE estado = 'PARCIAL';
ALTER TABLE inventario.detalle_picking
    ADD CONSTRAINT chk_detalle_picking_estado CHECK (
        estado IN ('PENDIENTE', 'RECOGIDO', 'INCOMPLETO', 'CONFIRMADO', 'CANCELADO')
    );

ALTER TABLE inventario.solicitudes_distribucion DROP CONSTRAINT IF EXISTS chk_solicitud_estado;
UPDATE inventario.solicitudes_distribucion
SET estado = CASE estado
    WHEN 'EN_PREPARACION' THEN 'EN_PROCESO'
    WHEN 'PARCIAL' THEN 'EN_PROCESO'
    WHEN 'DESPACHADA' THEN 'COMPLETADA'
    ELSE estado
END
WHERE estado IN ('EN_PREPARACION', 'PARCIAL', 'DESPACHADA');
ALTER TABLE inventario.solicitudes_distribucion
    ADD CONSTRAINT chk_solicitud_estado CHECK (
        estado IN ('PENDIENTE', 'EN_PROCESO', 'COMPLETADA', 'CANCELADA')
    );

COMMIT;
