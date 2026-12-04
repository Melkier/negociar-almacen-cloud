package com.grupo05.negociar.service.inventario.impl;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.model.entidades.catalogo.Producto;
import com.grupo05.negociar.model.entidades.catalogo.Ubicacion;
import com.grupo05.negociar.model.entidades.inventario.Existencia;
import com.grupo05.negociar.model.entidades.inventario.Lote;
import com.grupo05.negociar.repository.catalogo.ProductoRepository;
import com.grupo05.negociar.repository.catalogo.UbicacionRepository;
import com.grupo05.negociar.repository.inventario.ExistenciaRepository;
import com.grupo05.negociar.repository.inventario.LoteRepository;
import com.grupo05.negociar.service.inventario.ExistenciaService;
import lombok.RequiredArgsConstructor;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ExistenciaServiceImpl implements ExistenciaService {

    @Override
    public org.springframework.data.domain.Page<Existencia> listarPaginado(
            Long idProducto, org.springframework.data.domain.Pageable pageable) {
        var limitada = org.springframework.data.domain.PageRequest.of(pageable.getPageNumber(),
                Math.min(50, pageable.getPageSize()), org.springframework.data.domain.Sort.by("idExistencia"));
        return idProducto == null ? existenciaRepository.findAll(limitada)
                : existenciaRepository.findByProducto_IdProducto(idProducto, limitada);
    }

    private final ExistenciaRepository existenciaRepository;
    private final ProductoRepository productoRepository;
    private final LoteRepository loteRepository;
    private final UbicacionRepository ubicacionRepository;
    private final EntityManager entityManager;

    @Override
    public Existencia obtenerOCrear(Long idProducto, Long idLote, Long idUbicacion) {
        return existenciaRepository.findByLote_IdLoteAndUbicacion_IdUbicacion(idLote, idUbicacion)
                .orElseGet(() -> {
                    Producto producto = productoRepository.findById(idProducto)
                            .orElseThrow(() -> new ReglaNegocioException("Producto no encontrado"));
                    Lote lote = loteRepository.findById(idLote)
                            .orElseThrow(() -> new ReglaNegocioException("Lote no encontrado"));
                    Ubicacion ubicacion = ubicacionRepository.findById(idUbicacion)
                            .orElseThrow(() -> new ReglaNegocioException("Ubicación no encontrada"));

                    Existencia nueva = new Existencia();
                    nueva.setProducto(producto);
                    nueva.setLote(lote);
                    nueva.setUbicacion(ubicacion);
                    nueva.setStockFisico(0L);
                    nueva.setStockReservado(0L);
                    nueva.setFechaActualizacion(OffsetDateTime.now());
                    return existenciaRepository.save(nueva);
                });
    }

    @Override
    @Transactional
    public Existencia modificarStockFisico(Long idExistencia, long cantidadDelta) {
        if (cantidadDelta > 0) bloquearUbicacion(idExistencia, true);
        Existencia existencia = bloquearSaldoActual(idExistencia);

        long nuevoFisico = sumarStock(existencia.getStockFisico(), cantidadDelta);
        if (nuevoFisico < 0) {
            throw new ReglaNegocioException("Operación rechazada: generaría saldo físico negativo");
        }
        if (nuevoFisico < existencia.getStockReservado()) {
            throw new ReglaNegocioException("Operación rechazada: el stock físico no puede ser menor al reservado (" + existencia.getStockReservado() + ")");
        }

        existencia.setStockFisico(nuevoFisico);
        existencia.setFechaActualizacion(OffsetDateTime.now());
        return existenciaRepository.save(existencia);
    }

    @Override
    @Transactional
    public Existencia modificarStockReservado(Long idExistencia, long cantidadDelta) {
        if (cantidadDelta > 0) bloquearUbicacion(idExistencia, true);
        Existencia existencia = bloquearSaldoActual(idExistencia);

        long nuevoReservado = sumarStock(existencia.getStockReservado(), cantidadDelta);
        if (nuevoReservado < 0) {
            throw new ReglaNegocioException("Operación rechazada: el stock reservado no puede ser negativo");
        }
        if (nuevoReservado > existencia.getStockFisico()) {
            throw new ReglaNegocioException("Operación rechazada: el stock reservado (" + nuevoReservado + ") no puede superar el stock físico (" + existencia.getStockFisico() + ")");
        }

        existencia.setStockReservado(nuevoReservado);
        existencia.setFechaActualizacion(OffsetDateTime.now());
        return existenciaRepository.save(existencia);
    }

    @Override
    @Transactional
    public void consumirStockReservado(Long idExistencia, long cantidad) {
        if (cantidad <= 0) {
            throw new ReglaNegocioException("La cantidad a consumir debe ser mayor a cero");
        }
        if (existenciaRepository.consumirStockReservado(idExistencia, cantidad) != 1) {
            throw new ReglaNegocioException(
                    "No se pudo consumir la reserva: la existencia no tiene saldo físico y reservado suficiente");
        }
    }

    private long sumarStock(long stockActual, long cantidadDelta) {
        try {
            return Math.addExact(stockActual, cantidadDelta);
        } catch (ArithmeticException e) {
            throw new ReglaNegocioException("La operación supera el límite de stock permitido");
        }
    }

    private Existencia bloquearSaldoActual(Long idExistencia) {
        Existencia existencia = existenciaRepository.findByIdWithLock(idExistencia)
                .orElseThrow(() -> new ReglaNegocioException("Existencia no encontrada con ID: " + idExistencia));
        // Una consulta anterior (p. ej. en picking) puede haber dejado un saldo antiguo en
        // el contexto JPA. Obtener el lock no refresca esa instancia ya administrada.
        entityManager.refresh(existencia, LockModeType.PESSIMISTIC_WRITE);
        return existencia;
    }

    @Override
    @Transactional
    public Existencia obtenerPorIdConBloqueo(Long idExistencia) {
        bloquearUbicacion(idExistencia, false);
        return bloquearSaldoActual(idExistencia);
    }

    private void bloquearUbicacion(Long idExistencia, boolean requiereActiva) {
        Ubicacion ubicacion = ubicacionRepository.findByExistenciaWithLock(idExistencia)
                .orElseThrow(() -> new ReglaNegocioException("Existencia no encontrada con ID: " + idExistencia));
        entityManager.refresh(ubicacion, LockModeType.PESSIMISTIC_WRITE);
        if (requiereActiva && !Boolean.TRUE.equals(ubicacion.getEstado())) {
            throw new ReglaNegocioException("No se puede ingresar ni reservar stock en una ubicación inactiva");
        }
    }

    @Override
    public List<Existencia> consultarStockPorProducto(Long idProducto) {
        return existenciaRepository.findByProducto_IdProducto(idProducto);
    }

    @Override
    public List<Existencia> consultarStockPorUbicacion(Long idUbicacion) {
        return existenciaRepository.findByUbicacion_IdUbicacion(idUbicacion);
    }

    @Override
    public Existencia obtenerPorId(Long id) {
        return existenciaRepository.findById(id)
                .orElseThrow(() -> new ReglaNegocioException("Existencia no encontrada con ID: " + id));
    }

    @Override
    public List<Existencia> listarTodas() {
        return existenciaRepository.findAll();
    }
}
