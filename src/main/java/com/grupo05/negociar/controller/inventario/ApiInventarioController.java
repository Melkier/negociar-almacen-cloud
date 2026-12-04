package com.grupo05.negociar.controller.inventario;

import com.grupo05.negociar.model.entidades.inventario.Existencia;
import com.grupo05.negociar.repository.inventario.ExistenciaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/inventario")
@RequiredArgsConstructor
public class ApiInventarioController {

    private final ExistenciaRepository existenciaRepository;

    @GetMapping("/existencias")
    public List<ExistenciaResponse> listarExistencias() {
        return existenciaRepository.findTop500ByOrderByIdExistenciaAsc().stream()
                .map(existencia -> new ExistenciaResponse(
                        existencia.getIdExistencia(),
                        existencia.getProducto().getIdProducto(),
                        existencia.getProducto().getCodigo(),
                        existencia.getProducto().getNombre(),
                        existencia.getLote().getCodigoLote(),
                        existencia.getLote().getFechaVencimiento(),
                        existencia.getUbicacion().getIdUbicacion(),
                        existencia.getUbicacion().getCodigo(),
                        existencia.getUbicacion().getNombre(),
                        existencia.getStockFisico(),
                        existencia.getStockReservado(),
                        existencia.getStockDisponible()))
                .toList();
    }

    public record ExistenciaResponse(
            Long idExistencia,
            Long idProducto,
            String codigoProducto,
            String producto,
            String codigoLote,
            LocalDate fechaVencimiento,
            Long idUbicacion,
            String codigoUbicacion,
            String ubicacion,
            Long stockFisico,
            Long stockReservado,
            Long stockDisponible) {}
}
