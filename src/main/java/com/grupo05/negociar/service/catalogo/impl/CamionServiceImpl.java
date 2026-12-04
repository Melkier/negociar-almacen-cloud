package com.grupo05.negociar.service.catalogo.impl;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.model.entidades.catalogo.Camion;
import com.grupo05.negociar.repository.catalogo.CamionRepository;
import com.grupo05.negociar.service.catalogo.CamionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CamionServiceImpl implements CamionService {

    private final CamionRepository camionRepository;

    @Override
    @Transactional
    public Camion registrar(Camion camion) {
        if (camion.getCodigo() == null || camion.getCodigo().isBlank()
                || camion.getCodigo().trim().length() > 30) {
            throw new ReglaNegocioException("Ingresa un código de camión de hasta 30 caracteres");
        }
        if (camion.getPlaca() == null || camion.getPlaca().isBlank()
                || camion.getPlaca().trim().length() > 20) {
            throw new ReglaNegocioException("Ingresa una placa de hasta 20 caracteres");
        }
        if (camion.getCapacidadCargaKg() == null
                || camion.getCapacidadCargaKg().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ReglaNegocioException("La capacidad de carga debe ser mayor a cero");
        }

        String codigo = camion.getCodigo().trim().toUpperCase();
        String placa = camion.getPlaca().trim().toUpperCase();
        if (camionRepository.existsByCodigoIgnoreCase(codigo)) {
            throw new ReglaNegocioException("Ya existe un camión con ese código");
        }
        if (camionRepository.existsByPlacaIgnoreCase(placa)) {
            throw new ReglaNegocioException("Ya existe un camión con esa placa");
        }

        camion.setCodigo(codigo);
        camion.setPlaca(placa);
        if (camion.getDescripcion() != null) {
            camion.setDescripcion(camion.getDescripcion().trim());
        }
        camion.setEstado(true);
        return camionRepository.save(camion);
    }

    @Override
    @Transactional
    public void cambiarEstado(Long id, boolean estado) {
        Camion camion = obtenerPorId(id);
        camion.setEstado(estado);
        camionRepository.save(camion);
    }

    @Override
    @Transactional(readOnly = true)
    public Camion obtenerPorId(Long id) {
        return camionRepository.findById(id)
                .orElseThrow(() -> new ReglaNegocioException("Camión no encontrado con ID: " + id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Camion> listarTodos() {
        return camionRepository.findAllByOrderByCodigoAsc();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Camion> listarActivos() {
        return camionRepository.findByEstadoTrueOrderByCodigoAsc();
    }
}
