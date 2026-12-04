package com.grupo05.negociar.service.inventario;

import com.grupo05.negociar.model.entidades.inventario.Existencia;

import java.util.List;

public interface ExistenciaService {

    org.springframework.data.domain.Page<com.grupo05.negociar.model.entidades.inventario.Existencia> listarPaginado(
            Long idProducto, org.springframework.data.domain.Pageable pageable);

    Existencia obtenerOCrear(Long idProducto, Long idLote, Long idUbicacion);

    /** En una transacción de escritura, bloquea primero ubicación y después saldo. */
    Existencia obtenerPorIdConBloqueo(Long idExistencia);

    Existencia modificarStockFisico(Long idExistencia, long cantidadDelta);

    Existencia modificarStockReservado(Long idExistencia, long cantidadDelta);

    void consumirStockReservado(Long idExistencia, long cantidad);

    List<Existencia> consultarStockPorProducto(Long idProducto);

    List<Existencia> consultarStockPorUbicacion(Long idUbicacion);

    Existencia obtenerPorId(Long id);

    List<Existencia> listarTodas();
}
