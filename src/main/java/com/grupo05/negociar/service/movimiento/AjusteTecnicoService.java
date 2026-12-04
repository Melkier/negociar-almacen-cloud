package com.grupo05.negociar.service.movimiento;

import com.grupo05.negociar.model.entidades.movimiento.AjusteTecnico;

import java.util.List;

public interface AjusteTecnicoService {

    com.grupo05.negociar.model.entidades.movimiento.SolicitudAjuste solicitar(
            Long idExistencia, long cantidadConteo, String motivo, String observacion, Long idSolicitante);

    AjusteTecnico aprobar(Long idSolicitud, Long idAutorizante);

    List<com.grupo05.negociar.model.entidades.movimiento.SolicitudAjuste> listarPendientes();

    AjusteTecnico obtenerPorId(Long id);

    List<AjusteTecnico> listarTodos();
}
