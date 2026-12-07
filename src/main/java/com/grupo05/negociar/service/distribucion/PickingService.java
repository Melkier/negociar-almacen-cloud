package com.grupo05.negociar.service.distribucion;

import com.grupo05.negociar.model.entidades.distribucion.Picking;
import com.grupo05.negociar.service.distribucion.dto.ProgresoLineaPickingDTO;

import java.math.BigDecimal;
import java.util.List;

public interface PickingService {

    Picking crearPicking(Long idSolicitud, String responsable);

    void asignarResponsable(Long idPicking, String responsable);

    void aceptarPicking(Long idPicking);

    void registrarRecogidaYReserva(Long idPicking, Long idDetalleSolicitud, Long idExistencia, long cantidadRecogida);

    void completarPicking(Long idPicking, boolean permitirParcial);

    void asignarCamion(Long idPicking, Long idCamion);

    void confirmarDespacho(Long idPicking, Long idUsuario, String direccionDespacho, Long idCamionConfirmado);

    BigDecimal calcularPesoDespacho(Long idPicking);

    void liberarReservas(Long idPicking);

    Picking obtenerPorId(Long id);

    List<Picking> listarPorSolicitud(Long idSolicitud);

    List<Picking> listarTodos();

    List<ProgresoLineaPickingDTO> obtenerProgresoLineas(Long idPicking);
}
