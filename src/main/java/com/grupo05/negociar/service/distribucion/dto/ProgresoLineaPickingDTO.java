package com.grupo05.negociar.service.distribucion.dto;

import com.grupo05.negociar.model.entidades.distribucion.DetalleSolicitud;

public record ProgresoLineaPickingDTO(
        DetalleSolicitud detalleSolicitud,
        long cantidadSolicitada,
        long cantidadDespachada,
        long cantidadRecogida,
        long cantidadPendiente) {
}
