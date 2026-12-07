package com.grupo05.negociar.repository.catalogo;

import com.grupo05.negociar.model.entidades.catalogo.Camion;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CamionRepository extends JpaRepository<Camion, Long> {

    boolean existsByCodigoIgnoreCase(String codigo);

    boolean existsByPlacaIgnoreCase(String placa);

    List<Camion> findAllByOrderByCodigoAsc();

    List<Camion> findByEstadoTrueOrderByCodigoAsc();

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT c FROM Camion c WHERE c.idCamion = :id")
    Optional<Camion> findByIdForDispatch(@Param("id") Long id);
}
