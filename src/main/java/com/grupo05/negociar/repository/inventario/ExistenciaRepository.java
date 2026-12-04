package com.grupo05.negociar.repository.inventario;

import com.grupo05.negociar.model.entidades.inventario.Existencia;
import com.grupo05.negociar.service.catalogo.dto.StockProductoDTO;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface ExistenciaRepository extends JpaRepository<Existencia, Long> {

    Optional<Existencia> findByLote_IdLoteAndUbicacion_IdUbicacion(Long idLote, Long idUbicacion);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM Existencia e WHERE e.idExistencia = :idExistencia")
    Optional<Existencia> findByIdWithLock(@Param("idExistencia") Long idExistencia);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM Existencia e JOIN e.lote l " +
           "WHERE e.producto.idProducto = :idProducto " +
           "AND e.ubicacion.idUbicacion = :idUbicacion " +
           "AND l.estado = true " +
           "AND (l.fechaVencimiento IS NULL OR l.fechaVencimiento > :fechaCorte) " +
           "AND (e.stockFisico - e.stockReservado) > 0 " +
           "ORDER BY l.fechaVencimiento ASC NULLS LAST, l.fechaRecepcion ASC, e.idExistencia ASC")
    List<Existencia> findStockDisponibleFefoFifo(
            @Param("idProducto") Long idProducto,
            @Param("idUbicacion") Long idUbicacion,
            @Param("fechaCorte") LocalDate fechaCorte);

    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE inventario.existencias
            SET stock_fisico = stock_fisico - :cantidad,
                stock_reservado = stock_reservado - :cantidad,
                fecha_actualizacion = CURRENT_TIMESTAMP
            WHERE id_existencia = :idExistencia
              AND :cantidad > 0
              AND stock_fisico >= :cantidad
              AND stock_reservado >= :cantidad
              AND stock_reservado <= stock_fisico
            """, nativeQuery = true)
    int consumirStockReservado(
            @Param("idExistencia") Long idExistencia,
            @Param("cantidad") long cantidad);

    @EntityGraph(attributePaths = {"producto", "lote", "ubicacion"})
    List<Existencia> findByProducto_IdProducto(Long idProducto);

    @EntityGraph(attributePaths = {"producto", "lote", "ubicacion"})
    org.springframework.data.domain.Page<Existencia> findByProducto_IdProducto(
            Long idProducto, org.springframework.data.domain.Pageable pageable);

    @EntityGraph(attributePaths = {"producto", "lote", "ubicacion"})
    org.springframework.data.domain.Page<Existencia> findAll(org.springframework.data.domain.Pageable pageable);

    @Query("""
            SELECT new com.grupo05.negociar.service.catalogo.dto.StockProductoDTO(
                e.producto.idProducto,
                COALESCE(SUM(e.stockFisico), 0L),
                COALESCE(SUM(e.stockFisico - e.stockReservado), 0L))
            FROM Existencia e
            WHERE e.producto.idProducto IN :idsProducto
            GROUP BY e.producto.idProducto
            """)
    List<StockProductoDTO> resumirStockPorProductos(@Param("idsProducto") List<Long> idsProducto);

    List<Existencia> findByUbicacion_IdUbicacion(Long idUbicacion);

    @EntityGraph(attributePaths = {"producto", "lote", "ubicacion"})
    List<Existencia> findAll();

    @EntityGraph(attributePaths = {"producto", "lote", "ubicacion"})
    List<Existencia> findTop500ByOrderByIdExistenciaAsc();

    boolean existsByUbicacion_IdUbicacionAndStockFisicoGreaterThan(Long idUbicacion, Long saldo);
}
