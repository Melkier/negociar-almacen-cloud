package com.grupo05.negociar.repository.distribucion;

import com.grupo05.negociar.model.entidades.distribucion.DetalleSolicitud;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DetalleSolicitudRepository extends JpaRepository<DetalleSolicitud, Long> {

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"producto"})
    List<DetalleSolicitud> findBySolicitud_IdSolicitud(Long idSolicitud);

}
