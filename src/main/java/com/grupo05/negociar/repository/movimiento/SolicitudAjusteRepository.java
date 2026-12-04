package com.grupo05.negociar.repository.movimiento;

import com.grupo05.negociar.model.entidades.movimiento.SolicitudAjuste;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface SolicitudAjusteRepository extends JpaRepository<SolicitudAjuste, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SolicitudAjuste s where s.id = :id")
    Optional<SolicitudAjuste> findByIdWithLock(@Param("id") Long id);
    @EntityGraph(attributePaths = {"existencia", "existencia.producto", "solicitante"})
    List<SolicitudAjuste> findByEstadoOrderByFechaSolicitudAsc(String estado);
}
