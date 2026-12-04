package com.grupo05.negociar.repository.catalogo;

import com.grupo05.negociar.model.entidades.catalogo.Ubicacion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

@Repository
public interface UbicacionRepository extends JpaRepository<Ubicacion, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM Ubicacion u WHERE u.idUbicacion = :id")
    Optional<Ubicacion> findByIdWithLock(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM Ubicacion u WHERE u.idUbicacion = " +
            "(SELECT e.ubicacion.idUbicacion FROM Existencia e WHERE e.idExistencia = :idExistencia)")
    Optional<Ubicacion> findByExistenciaWithLock(@Param("idExistencia") Long idExistencia);

    Optional<Ubicacion> findByCodigo(String codigo);

    boolean existsByCodigo(String codigo);

    List<Ubicacion> findByEstadoTrue();

    List<Ubicacion> findByTipo(String tipo);
}
