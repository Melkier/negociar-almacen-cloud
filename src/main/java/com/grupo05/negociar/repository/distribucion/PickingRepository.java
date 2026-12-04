package com.grupo05.negociar.repository.distribucion;

import com.grupo05.negociar.model.entidades.distribucion.Picking;
import com.grupo05.negociar.model.enums.EstadoPicking;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PickingRepository extends JpaRepository<Picking, Long> {

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"solicitud", "camion"})
    List<Picking> findAll();

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {
            "solicitud.detalles.producto",
            "detalles.existencia.lote",
            "detalles.existencia.ubicacion",
            "camion"
    })
    Optional<Picking> findById(Long id);

    Optional<Picking> findByCodigoPicking(String codigoPicking);

    boolean existsByCodigoPicking(String codigoPicking);

    List<Picking> findBySolicitud_IdSolicitud(Long idSolicitud);

    List<Picking> findByEstado(EstadoPicking estado);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Picking p WHERE p.idPicking = :idPicking")
    Optional<Picking> findByIdWithLock(@Param("idPicking") Long idPicking);
}
