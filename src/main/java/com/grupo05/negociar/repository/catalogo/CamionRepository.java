package com.grupo05.negociar.repository.catalogo;

import com.grupo05.negociar.model.entidades.catalogo.Camion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CamionRepository extends JpaRepository<Camion, Long> {

    boolean existsByCodigoIgnoreCase(String codigo);

    boolean existsByPlacaIgnoreCase(String placa);

    List<Camion> findAllByOrderByCodigoAsc();

    List<Camion> findByEstadoTrueOrderByCodigoAsc();
}
