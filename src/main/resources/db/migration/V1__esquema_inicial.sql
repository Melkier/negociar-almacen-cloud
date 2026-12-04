-- Esquema sin datos ni credenciales derivado del esquema PostgreSQL existente.
CREATE SCHEMA IF NOT EXISTS inventario;

CREATE TABLE inventario.ajustes_tecnicos (
    id_ajuste bigint NOT NULL,
    id_movimiento bigint NOT NULL,
    id_usuario bigint NOT NULL,
    motivo character varying(250) NOT NULL,
    cantidad_anterior bigint NOT NULL,
    cantidad_nueva bigint NOT NULL,
    fecha_ajuste timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    observacion text,
    CONSTRAINT chk_ajuste_cantidades CHECK (((cantidad_anterior >= 0) AND (cantidad_nueva >= 0)))
);

CREATE TABLE inventario.auditoria_eventos (
    id_evento bigint NOT NULL,
    id_usuario bigint,
    entidad character varying(100) NOT NULL,
    id_registro character varying(100),
    accion character varying(30) NOT NULL,
    fecha_evento timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    detalle text,
    datos_anteriores text,
    datos_nuevos text,
    CONSTRAINT chk_auditoria_accion CHECK (((accion)::text = ANY ((ARRAY['INSERTAR'::character varying, 'ACTUALIZAR'::character varying, 'ELIMINAR'::character varying, 'CONFIRMAR'::character varying, 'CANCELAR'::character varying, 'INICIAR_SESION'::character varying])::text[])))
);

CREATE TABLE inventario.camiones (
    id_camion bigint NOT NULL,
    codigo character varying(30) NOT NULL,
    placa character varying(20) NOT NULL,
    descripcion character varying(150),
    capacidad_carga_kg numeric(12,3) NOT NULL,
    estado boolean DEFAULT true NOT NULL,
    CONSTRAINT chk_camion_capacidad CHECK ((capacidad_carga_kg > (0)::numeric))
);

CREATE TABLE inventario.categorias (
    id_categoria bigint NOT NULL,
    nombre character varying(100) NOT NULL,
    descripcion text,
    estado boolean DEFAULT true NOT NULL,
    fecha_creacion timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE inventario.detalle_movimiento (
    id_detalle_movimiento bigint NOT NULL,
    id_movimiento bigint NOT NULL,
    id_existencia bigint NOT NULL,
    operacion character varying(10) NOT NULL,
    cantidad bigint NOT NULL,
    CONSTRAINT chk_cantidad_detalle CHECK ((cantidad > 0)),
    CONSTRAINT chk_operacion_detalle CHECK (((operacion)::text = ANY ((ARRAY['ENTRADA'::character varying, 'SALIDA'::character varying])::text[])))
);

CREATE TABLE inventario.detalle_picking (
    id_detalle_picking bigint NOT NULL,
    id_picking bigint NOT NULL,
    id_detalle_solicitud bigint NOT NULL,
    id_existencia bigint NOT NULL,
    cantidad_requerida bigint NOT NULL,
    cantidad_recogida bigint DEFAULT 0 NOT NULL,
    estado character varying(20) DEFAULT 'PENDIENTE'::character varying NOT NULL,
    id_producto bigint NOT NULL,
    CONSTRAINT chk_detalle_picking_estado CHECK (((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'RECOGIDO'::character varying, 'INCOMPLETO'::character varying, 'CONFIRMADO'::character varying, 'CANCELADO'::character varying])::text[]))),
    CONSTRAINT chk_picking_cantidad_recogida CHECK (((cantidad_recogida >= 0) AND (cantidad_recogida <= cantidad_requerida))),
    CONSTRAINT chk_picking_cantidad_requerida CHECK ((cantidad_requerida > 0))
);

CREATE TABLE inventario.detalle_solicitud (
    id_detalle_solicitud bigint NOT NULL,
    id_solicitud bigint NOT NULL,
    id_producto bigint NOT NULL,
    cantidad_solicitada bigint NOT NULL,
    observacion text,
    CONSTRAINT chk_cantidad_solicitada CHECK ((cantidad_solicitada > 0))
);

CREATE TABLE inventario.existencias (
    id_existencia bigint NOT NULL,
    id_lote bigint NOT NULL,
    id_ubicacion bigint NOT NULL,
    stock_fisico bigint DEFAULT 0 NOT NULL,
    stock_reservado bigint DEFAULT 0 NOT NULL,
    stock_disponible bigint GENERATED ALWAYS AS ((stock_fisico - stock_reservado)) STORED,
    fecha_actualizacion timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    id_producto bigint NOT NULL,
    CONSTRAINT chk_stock_fisico CHECK ((stock_fisico >= 0)),
    CONSTRAINT chk_stock_reservado CHECK (((stock_reservado >= 0) AND (stock_reservado <= stock_fisico)))
);

CREATE TABLE inventario.lotes (
    id_lote bigint NOT NULL,
    id_producto bigint NOT NULL,
    codigo_lote character varying(80) NOT NULL,
    fecha_fabricacion date,
    fecha_vencimiento date,
    fecha_recepcion timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    observacion text,
    estado boolean DEFAULT true NOT NULL,
    CONSTRAINT chk_lote_fechas CHECK (((fecha_fabricacion IS NULL) OR (fecha_vencimiento IS NULL) OR (fecha_vencimiento >= fecha_fabricacion)))
);

CREATE TABLE inventario.movimientos_inventario (
    id_movimiento bigint NOT NULL,
    tipo_movimiento character varying(20) NOT NULL,
    fecha_movimiento timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    estado character varying(20) DEFAULT 'CONFIRMADO'::character varying NOT NULL,
    observacion text,
    documento_referencia character varying(100),
    id_usuario bigint,
    id_proveedor bigint,
    CONSTRAINT chk_entrada_con_proveedor CHECK ((((tipo_movimiento)::text <> 'ENTRADA'::text) OR (id_proveedor IS NOT NULL))),
    CONSTRAINT chk_estado_movimiento CHECK (((estado)::text = ANY ((ARRAY['CONFIRMADO'::character varying, 'ANULADO'::character varying])::text[]))),
    CONSTRAINT chk_tipo_movimiento CHECK (((tipo_movimiento)::text = ANY ((ARRAY['ENTRADA'::character varying, 'SALIDA'::character varying, 'AJUSTE'::character varying, 'TRASLADO'::character varying])::text[])))
);

CREATE TABLE inventario.notificaciones (
    id_notificacion bigint NOT NULL,
    id_producto bigint,
    tipo character varying(40) NOT NULL,
    destinatario character varying(150) NOT NULL,
    asunto character varying(200) NOT NULL,
    mensaje text NOT NULL,
    estado character varying(20) DEFAULT 'PENDIENTE'::character varying NOT NULL,
    fecha_creacion timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    fecha_envio timestamp with time zone,
    intentos integer DEFAULT 0 NOT NULL,
    error_envio text,
    CONSTRAINT chk_notificacion_estado CHECK (((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'ENVIADA'::character varying, 'ERROR'::character varying])::text[]))),
    CONSTRAINT chk_notificacion_intentos CHECK ((intentos >= 0))
);

CREATE TABLE inventario.permisos (
    id_permiso bigint NOT NULL,
    nombre character varying(80) NOT NULL,
    descripcion text
);

CREATE TABLE inventario.pickings (
    id_picking bigint NOT NULL,
    codigo_picking character varying(30) NOT NULL,
    id_solicitud bigint NOT NULL,
    fecha_inicio timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    fecha_confirmacion timestamp with time zone,
    responsable character varying(150),
    estado character varying(20) DEFAULT 'PENDIENTE'::character varying NOT NULL,
    observacion text,
    fecha_aceptacion timestamp with time zone,
    direccion_despacho character varying(500),
    peso_total_kg numeric(12,3),
    id_camion bigint,
    CONSTRAINT chk_picking_estado CHECK (((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'ACEPTADO'::character varying, 'EN_PROCESO'::character varying, 'COMPLETADO'::character varying, 'CONFIRMADO'::character varying, 'DESPACHADO_PARCIAL'::character varying, 'CANCELADO'::character varying])::text[])))
);

CREATE TABLE inventario.productos (
    id_producto bigint NOT NULL,
    codigo character varying(50) NOT NULL,
    nombre character varying(150) NOT NULL,
    descripcion text,
    id_categoria bigint NOT NULL,
    unidad_presentacion character varying(80) NOT NULL,
    stock_minimo integer DEFAULT 0 NOT NULL,
    estado boolean DEFAULT true NOT NULL,
    fecha_creacion timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    peso_unitario_kg numeric(12,3) DEFAULT 0 NOT NULL,
    CONSTRAINT chk_producto_peso_unitario CHECK ((peso_unitario_kg >= (0)::numeric)),
    CONSTRAINT chk_producto_stock_minimo CHECK ((stock_minimo >= 0))
);

CREATE TABLE inventario.productos_proveedores (
    id_producto_proveedor bigint NOT NULL,
    id_producto bigint NOT NULL,
    id_proveedor bigint NOT NULL,
    codigo_producto_proveedor character varying(80),
    precio_referencia numeric(12,2),
    observacion text,
    fecha_registro timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    estado boolean DEFAULT true NOT NULL,
    CONSTRAINT chk_pp_precio CHECK (((precio_referencia IS NULL) OR (precio_referencia >= (0)::numeric)))
);

CREATE TABLE inventario.proveedores (
    id_proveedor bigint NOT NULL,
    razon_social character varying(150) NOT NULL,
    ruc character varying(11) NOT NULL,
    telefono character varying(20),
    correo character varying(150),
    direccion text,
    estado boolean DEFAULT true NOT NULL,
    fecha_creacion timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT chk_proveedor_ruc CHECK (((ruc)::text ~ '^[0-9]{11}$'::text))
);

CREATE TABLE inventario.reservas_inventario (
    id_reserva bigint NOT NULL,
    id_existencia bigint NOT NULL,
    cantidad bigint NOT NULL,
    estado character varying(20) DEFAULT 'ACTIVA'::character varying NOT NULL,
    fecha_reserva timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    fecha_cierre timestamp with time zone,
    observacion text,
    id_detalle_picking bigint,
    CONSTRAINT chk_reserva_cantidad CHECK ((cantidad > 0)),
    CONSTRAINT chk_reserva_estado CHECK (((estado)::text = ANY ((ARRAY['ACTIVA'::character varying, 'CONSUMIDA'::character varying, 'LIBERADA'::character varying])::text[])))
);

CREATE TABLE inventario.roles (
    id_rol bigint NOT NULL,
    nombre character varying(50) NOT NULL,
    descripcion text,
    estado boolean DEFAULT true NOT NULL
);

CREATE TABLE inventario.roles_permisos (
    id_rol bigint NOT NULL,
    id_permiso bigint NOT NULL
);

CREATE TABLE inventario.solicitudes_distribucion (
    id_solicitud bigint NOT NULL,
    codigo_solicitud character varying(30) NOT NULL,
    destino character varying(200) NOT NULL,
    responsable character varying(150),
    fecha_solicitud timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    fecha_requerida date,
    estado character varying(20) DEFAULT 'PENDIENTE'::character varying NOT NULL,
    observacion text,
    CONSTRAINT chk_solicitud_estado CHECK (((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'EN_PROCESO'::character varying, 'COMPLETADA'::character varying, 'CANCELADA'::character varying])::text[])))
);

CREATE TABLE inventario.ubicaciones (
    id_ubicacion bigint NOT NULL,
    codigo character varying(30) NOT NULL,
    nombre character varying(100) NOT NULL,
    tipo character varying(30) DEFAULT 'ALMACEN'::character varying NOT NULL,
    descripcion text,
    estado boolean DEFAULT true NOT NULL,
    fecha_creacion timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT chk_ubicacion_tipo CHECK (((tipo)::text = ANY ((ARRAY['ALMACEN'::character varying, 'ZONA'::character varying, 'ESTANTERIA'::character varying, 'PASILLO'::character varying, 'RECEPCION'::character varying, 'DESPACHO'::character varying])::text[])))
);

CREATE TABLE inventario.usuarios (
    id_usuario bigint NOT NULL,
    id_rol bigint NOT NULL,
    nombres character varying(100) NOT NULL,
    apellidos character varying(100) NOT NULL,
    correo character varying(150) NOT NULL,
    password_hash text NOT NULL,
    estado boolean DEFAULT true NOT NULL,
    fecha_creacion timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    ultimo_acceso timestamp with time zone,
    dni character varying(8)
);

ALTER TABLE inventario.ajustes_tecnicos ALTER COLUMN id_ajuste ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.ajustes_tecnicos_id_ajuste_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.auditoria_eventos ALTER COLUMN id_evento ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.auditoria_eventos_id_evento_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.camiones ALTER COLUMN id_camion ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.camiones_id_camion_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.categorias ALTER COLUMN id_categoria ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.categorias_id_categoria_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.detalle_movimiento ALTER COLUMN id_detalle_movimiento ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.detalle_movimiento_id_detalle_movimiento_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.detalle_picking ALTER COLUMN id_detalle_picking ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.detalle_picking_id_detalle_picking_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.detalle_solicitud ALTER COLUMN id_detalle_solicitud ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.detalle_solicitud_id_detalle_solicitud_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.existencias ALTER COLUMN id_existencia ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.existencias_id_existencia_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.lotes ALTER COLUMN id_lote ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.lotes_id_lote_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.movimientos_inventario ALTER COLUMN id_movimiento ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.movimientos_inventario_id_movimiento_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.notificaciones ALTER COLUMN id_notificacion ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.notificaciones_id_notificacion_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.permisos ALTER COLUMN id_permiso ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.permisos_id_permiso_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.pickings ALTER COLUMN id_picking ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.pickings_id_picking_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.productos ALTER COLUMN id_producto ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.productos_id_producto_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.productos_proveedores ALTER COLUMN id_producto_proveedor ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.productos_proveedores_id_producto_proveedor_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.proveedores ALTER COLUMN id_proveedor ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.proveedores_id_proveedor_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.reservas_inventario ALTER COLUMN id_reserva ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.reservas_inventario_id_reserva_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.roles ALTER COLUMN id_rol ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.roles_id_rol_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.solicitudes_distribucion ALTER COLUMN id_solicitud ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.solicitudes_distribucion_id_solicitud_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.ubicaciones ALTER COLUMN id_ubicacion ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.ubicaciones_id_ubicacion_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE inventario.usuarios ALTER COLUMN id_usuario ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME inventario.usuarios_id_usuario_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE ONLY inventario.ajustes_tecnicos
    ADD CONSTRAINT ajustes_tecnicos_id_movimiento_key UNIQUE (id_movimiento);

ALTER TABLE ONLY inventario.ajustes_tecnicos
    ADD CONSTRAINT ajustes_tecnicos_pkey PRIMARY KEY (id_ajuste);

ALTER TABLE ONLY inventario.auditoria_eventos
    ADD CONSTRAINT auditoria_eventos_pkey PRIMARY KEY (id_evento);

ALTER TABLE ONLY inventario.camiones
    ADD CONSTRAINT camiones_codigo_key UNIQUE (codigo);

ALTER TABLE ONLY inventario.camiones
    ADD CONSTRAINT camiones_pkey PRIMARY KEY (id_camion);

ALTER TABLE ONLY inventario.camiones
    ADD CONSTRAINT camiones_placa_key UNIQUE (placa);

ALTER TABLE ONLY inventario.categorias
    ADD CONSTRAINT categorias_nombre_key UNIQUE (nombre);

ALTER TABLE ONLY inventario.categorias
    ADD CONSTRAINT categorias_pkey PRIMARY KEY (id_categoria);

ALTER TABLE ONLY inventario.detalle_movimiento
    ADD CONSTRAINT detalle_movimiento_pkey PRIMARY KEY (id_detalle_movimiento);

ALTER TABLE ONLY inventario.detalle_picking
    ADD CONSTRAINT detalle_picking_pkey PRIMARY KEY (id_detalle_picking);

ALTER TABLE ONLY inventario.detalle_solicitud
    ADD CONSTRAINT detalle_solicitud_pkey PRIMARY KEY (id_detalle_solicitud);

ALTER TABLE ONLY inventario.existencias
    ADD CONSTRAINT existencias_pkey PRIMARY KEY (id_existencia);

ALTER TABLE ONLY inventario.lotes
    ADD CONSTRAINT lotes_pkey PRIMARY KEY (id_lote);

ALTER TABLE ONLY inventario.movimientos_inventario
    ADD CONSTRAINT movimientos_inventario_pkey PRIMARY KEY (id_movimiento);

ALTER TABLE ONLY inventario.notificaciones
    ADD CONSTRAINT notificaciones_pkey PRIMARY KEY (id_notificacion);

ALTER TABLE ONLY inventario.permisos
    ADD CONSTRAINT permisos_nombre_key UNIQUE (nombre);

ALTER TABLE ONLY inventario.permisos
    ADD CONSTRAINT permisos_pkey PRIMARY KEY (id_permiso);

ALTER TABLE ONLY inventario.pickings
    ADD CONSTRAINT pickings_codigo_picking_key UNIQUE (codigo_picking);

ALTER TABLE ONLY inventario.pickings
    ADD CONSTRAINT pickings_pkey PRIMARY KEY (id_picking);

ALTER TABLE ONLY inventario.productos
    ADD CONSTRAINT productos_codigo_key UNIQUE (codigo);

ALTER TABLE ONLY inventario.productos
    ADD CONSTRAINT productos_pkey PRIMARY KEY (id_producto);

ALTER TABLE ONLY inventario.productos_proveedores
    ADD CONSTRAINT productos_proveedores_pkey PRIMARY KEY (id_producto_proveedor);

ALTER TABLE ONLY inventario.proveedores
    ADD CONSTRAINT proveedores_pkey PRIMARY KEY (id_proveedor);

ALTER TABLE ONLY inventario.proveedores
    ADD CONSTRAINT proveedores_ruc_key UNIQUE (ruc);

ALTER TABLE ONLY inventario.reservas_inventario
    ADD CONSTRAINT reservas_inventario_pkey PRIMARY KEY (id_reserva);

ALTER TABLE ONLY inventario.roles
    ADD CONSTRAINT roles_nombre_key UNIQUE (nombre);

ALTER TABLE ONLY inventario.roles_permisos
    ADD CONSTRAINT roles_permisos_pkey PRIMARY KEY (id_rol, id_permiso);

ALTER TABLE ONLY inventario.roles
    ADD CONSTRAINT roles_pkey PRIMARY KEY (id_rol);

ALTER TABLE ONLY inventario.solicitudes_distribucion
    ADD CONSTRAINT solicitudes_distribucion_codigo_solicitud_key UNIQUE (codigo_solicitud);

ALTER TABLE ONLY inventario.solicitudes_distribucion
    ADD CONSTRAINT solicitudes_distribucion_pkey PRIMARY KEY (id_solicitud);

ALTER TABLE ONLY inventario.ubicaciones
    ADD CONSTRAINT ubicaciones_codigo_key UNIQUE (codigo);

ALTER TABLE ONLY inventario.ubicaciones
    ADD CONSTRAINT ubicaciones_pkey PRIMARY KEY (id_ubicacion);

ALTER TABLE ONLY inventario.usuarios
    ADD CONSTRAINT uk_usuarios_dni UNIQUE (dni);

ALTER TABLE ONLY inventario.detalle_solicitud
    ADD CONSTRAINT uq_detalle_solicitud_producto UNIQUE (id_detalle_solicitud, id_producto);

ALTER TABLE ONLY inventario.existencias
    ADD CONSTRAINT uq_existencia_lote_ubicacion UNIQUE (id_lote, id_ubicacion);

ALTER TABLE ONLY inventario.existencias
    ADD CONSTRAINT uq_existencia_producto UNIQUE (id_existencia, id_producto);

ALTER TABLE ONLY inventario.lotes
    ADD CONSTRAINT uq_lote_id_producto UNIQUE (id_lote, id_producto);

ALTER TABLE ONLY inventario.lotes
    ADD CONSTRAINT uq_lote_producto UNIQUE (id_producto, codigo_lote);

ALTER TABLE ONLY inventario.productos_proveedores
    ADD CONSTRAINT uq_producto_proveedor UNIQUE (id_producto, id_proveedor);

ALTER TABLE ONLY inventario.usuarios
    ADD CONSTRAINT usuarios_correo_key UNIQUE (correo);

ALTER TABLE ONLY inventario.usuarios
    ADD CONSTRAINT usuarios_pkey PRIMARY KEY (id_usuario);

ALTER TABLE ONLY inventario.ajustes_tecnicos
    ADD CONSTRAINT fk_ajuste_movimiento FOREIGN KEY (id_movimiento) REFERENCES inventario.movimientos_inventario(id_movimiento);

ALTER TABLE ONLY inventario.ajustes_tecnicos
    ADD CONSTRAINT fk_ajuste_usuario FOREIGN KEY (id_usuario) REFERENCES inventario.usuarios(id_usuario);

ALTER TABLE ONLY inventario.auditoria_eventos
    ADD CONSTRAINT fk_auditoria_usuario FOREIGN KEY (id_usuario) REFERENCES inventario.usuarios(id_usuario);

ALTER TABLE ONLY inventario.detalle_movimiento
    ADD CONSTRAINT fk_detalle_existencia FOREIGN KEY (id_existencia) REFERENCES inventario.existencias(id_existencia);

ALTER TABLE ONLY inventario.detalle_movimiento
    ADD CONSTRAINT fk_detalle_movimiento FOREIGN KEY (id_movimiento) REFERENCES inventario.movimientos_inventario(id_movimiento);

ALTER TABLE ONLY inventario.detalle_picking
    ADD CONSTRAINT fk_detalle_picking FOREIGN KEY (id_picking) REFERENCES inventario.pickings(id_picking);

ALTER TABLE ONLY inventario.detalle_solicitud
    ADD CONSTRAINT fk_detalle_solicitud FOREIGN KEY (id_solicitud) REFERENCES inventario.solicitudes_distribucion(id_solicitud);

ALTER TABLE ONLY inventario.detalle_solicitud
    ADD CONSTRAINT fk_detalle_solicitud_producto FOREIGN KEY (id_producto) REFERENCES inventario.productos(id_producto);

ALTER TABLE ONLY inventario.existencias
    ADD CONSTRAINT fk_existencia_lote FOREIGN KEY (id_lote) REFERENCES inventario.lotes(id_lote);

ALTER TABLE ONLY inventario.existencias
    ADD CONSTRAINT fk_existencia_lote_producto FOREIGN KEY (id_lote, id_producto) REFERENCES inventario.lotes(id_lote, id_producto);

ALTER TABLE ONLY inventario.existencias
    ADD CONSTRAINT fk_existencia_ubicacion FOREIGN KEY (id_ubicacion) REFERENCES inventario.ubicaciones(id_ubicacion);

ALTER TABLE ONLY inventario.lotes
    ADD CONSTRAINT fk_lote_producto FOREIGN KEY (id_producto) REFERENCES inventario.productos(id_producto);

ALTER TABLE ONLY inventario.movimientos_inventario
    ADD CONSTRAINT fk_movimiento_proveedor FOREIGN KEY (id_proveedor) REFERENCES inventario.proveedores(id_proveedor);

ALTER TABLE ONLY inventario.movimientos_inventario
    ADD CONSTRAINT fk_movimiento_usuario FOREIGN KEY (id_usuario) REFERENCES inventario.usuarios(id_usuario);

ALTER TABLE ONLY inventario.notificaciones
    ADD CONSTRAINT fk_notificacion_producto FOREIGN KEY (id_producto) REFERENCES inventario.productos(id_producto);

ALTER TABLE ONLY inventario.pickings
    ADD CONSTRAINT fk_picking_camion FOREIGN KEY (id_camion) REFERENCES inventario.camiones(id_camion);

ALTER TABLE ONLY inventario.detalle_picking
    ADD CONSTRAINT fk_picking_detalle_solicitud FOREIGN KEY (id_detalle_solicitud) REFERENCES inventario.detalle_solicitud(id_detalle_solicitud);

ALTER TABLE ONLY inventario.detalle_picking
    ADD CONSTRAINT fk_picking_existencia FOREIGN KEY (id_existencia) REFERENCES inventario.existencias(id_existencia);

ALTER TABLE ONLY inventario.detalle_picking
    ADD CONSTRAINT fk_picking_existencia_producto FOREIGN KEY (id_existencia, id_producto) REFERENCES inventario.existencias(id_existencia, id_producto);

ALTER TABLE ONLY inventario.detalle_picking
    ADD CONSTRAINT fk_picking_producto_solicitado FOREIGN KEY (id_detalle_solicitud, id_producto) REFERENCES inventario.detalle_solicitud(id_detalle_solicitud, id_producto);

ALTER TABLE ONLY inventario.pickings
    ADD CONSTRAINT fk_picking_solicitud FOREIGN KEY (id_solicitud) REFERENCES inventario.solicitudes_distribucion(id_solicitud);

ALTER TABLE ONLY inventario.productos_proveedores
    ADD CONSTRAINT fk_pp_producto FOREIGN KEY (id_producto) REFERENCES inventario.productos(id_producto);

ALTER TABLE ONLY inventario.productos_proveedores
    ADD CONSTRAINT fk_pp_proveedor FOREIGN KEY (id_proveedor) REFERENCES inventario.proveedores(id_proveedor);

ALTER TABLE ONLY inventario.productos
    ADD CONSTRAINT fk_producto_categoria FOREIGN KEY (id_categoria) REFERENCES inventario.categorias(id_categoria);

ALTER TABLE ONLY inventario.reservas_inventario
    ADD CONSTRAINT fk_reserva_detalle_picking FOREIGN KEY (id_detalle_picking) REFERENCES inventario.detalle_picking(id_detalle_picking);

ALTER TABLE ONLY inventario.reservas_inventario
    ADD CONSTRAINT fk_reserva_existencia FOREIGN KEY (id_existencia) REFERENCES inventario.existencias(id_existencia);

ALTER TABLE ONLY inventario.roles_permisos
    ADD CONSTRAINT fk_rp_permiso FOREIGN KEY (id_permiso) REFERENCES inventario.permisos(id_permiso);

ALTER TABLE ONLY inventario.roles_permisos
    ADD CONSTRAINT fk_rp_rol FOREIGN KEY (id_rol) REFERENCES inventario.roles(id_rol);

ALTER TABLE ONLY inventario.usuarios
    ADD CONSTRAINT fk_usuario_rol FOREIGN KEY (id_rol) REFERENCES inventario.roles(id_rol);

CREATE INDEX idx_auditoria_fecha ON inventario.auditoria_eventos USING btree (fecha_evento);

CREATE INDEX idx_auditoria_usuario ON inventario.auditoria_eventos USING btree (id_usuario);

CREATE INDEX idx_detalle_movimiento_cabecera ON inventario.detalle_movimiento USING btree (id_movimiento);

CREATE INDEX idx_detalle_picking_existencia ON inventario.detalle_picking USING btree (id_existencia);

CREATE INDEX idx_detalle_solicitud_producto ON inventario.detalle_solicitud USING btree (id_producto);

CREATE INDEX idx_existencias_lote ON inventario.existencias USING btree (id_lote);

CREATE INDEX idx_existencias_ubicacion ON inventario.existencias USING btree (id_ubicacion);

CREATE INDEX idx_lotes_producto ON inventario.lotes USING btree (id_producto);

CREATE INDEX idx_lotes_vencimiento ON inventario.lotes USING btree (fecha_vencimiento);

CREATE INDEX idx_movimientos_fecha ON inventario.movimientos_inventario USING btree (fecha_movimiento);

CREATE INDEX idx_notificaciones_estado_fecha ON inventario.notificaciones USING btree (estado, fecha_creacion);

CREATE INDEX idx_pickings_solicitud ON inventario.pickings USING btree (id_solicitud);

CREATE INDEX idx_productos_nombre ON inventario.productos USING btree (nombre);

CREATE INDEX idx_reservas_detalle_picking ON inventario.reservas_inventario USING btree (id_detalle_picking);

CREATE INDEX idx_reservas_existencia_estado ON inventario.reservas_inventario USING btree (id_existencia, estado);

CREATE INDEX idx_solicitudes_estado ON inventario.solicitudes_distribucion USING btree (estado);
