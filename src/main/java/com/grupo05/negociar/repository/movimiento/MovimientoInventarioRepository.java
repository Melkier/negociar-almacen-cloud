package com.grupo05.negociar.repository.movimiento;

import com.grupo05.negociar.model.entidades.movimiento.MovimientoInventario;
import com.grupo05.negociar.model.enums.TipoMovimiento;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface MovimientoInventarioRepository extends JpaRepository<MovimientoInventario, Long> {

    Optional<MovimientoInventario> findByClaveIdempotencia(String claveIdempotencia);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {
            "usuario", "proveedor", "detalles.existencia.producto",
            "detalles.existencia.lote", "detalles.existencia.ubicacion"
    })
    List<MovimientoInventario> findAll();

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {
            "usuario", "proveedor", "detalles.existencia.producto",
            "detalles.existencia.lote", "detalles.existencia.ubicacion"
    })
    Optional<MovimientoInventario> findById(Long id);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {
            "usuario", "proveedor", "detalles.existencia.producto",
            "detalles.existencia.lote", "detalles.existencia.ubicacion"
    })
    Page<MovimientoInventario> findAll(Pageable pageable);

    List<MovimientoInventario> findByTipoMovimiento(TipoMovimiento tipoMovimiento);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {
            "usuario", "proveedor", "detalles.existencia.producto",
            "detalles.existencia.lote", "detalles.existencia.ubicacion"
    })
    List<MovimientoInventario> findByFechaMovimientoBetweenOrderByFechaMovimientoAsc(
            OffsetDateTime desde, OffsetDateTime hasta);
}
