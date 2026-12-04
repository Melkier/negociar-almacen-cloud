ALTER TABLE inventario.auditoria_eventos DROP CONSTRAINT chk_auditoria_accion;
ALTER TABLE inventario.auditoria_eventos ADD CONSTRAINT chk_auditoria_accion
    CHECK (accion IN ('INSERTAR', 'ACTUALIZAR', 'ELIMINAR', 'CONFIRMAR',
                      'CANCELAR', 'INICIAR_SESION', 'BLOQUEAR_LOTE', 'LIBERAR_LOTE'));
