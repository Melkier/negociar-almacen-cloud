package com.grupo05.negociar.service.catalogo;

import com.grupo05.negociar.model.entidades.catalogo.Camion;

import java.util.List;

public interface CamionService {

    Camion registrar(Camion camion);

    void cambiarEstado(Long id, boolean estado);

    Camion obtenerPorId(Long id);

    List<Camion> listarTodos();

    List<Camion> listarActivos();
}
