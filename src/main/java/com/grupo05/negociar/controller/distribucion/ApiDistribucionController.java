package com.grupo05.negociar.controller.distribucion;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.model.entidades.distribucion.SolicitudDistribucion;
import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import com.grupo05.negociar.model.enums.EstadoSolicitud;
import com.grupo05.negociar.repository.distribucion.SolicitudDistribucionRepository;
import com.grupo05.negociar.service.distribucion.SolicitudDistribucionService;
import com.grupo05.negociar.service.distribucion.dto.LineaItemSolicitudDTO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/distribucion/solicitudes")
@RequiredArgsConstructor
@Validated
public class ApiDistribucionController {

    private final SolicitudDistribucionService solicitudService;
    private final SolicitudDistribucionRepository solicitudRepository;

    @GetMapping
    public List<SolicitudResponse> listarSolicitudes() {
        return solicitudRepository.findTop100ByOrderByFechaSolicitudDesc().stream()
                .map(solicitud -> new SolicitudResponse(
                        solicitud.getIdSolicitud(),
                        solicitud.getCodigoSolicitud(),
                        solicitud.getDestino(),
                        solicitud.getResponsable(),
                        solicitud.getFechaSolicitud(),
                        solicitud.getEstado(),
                        solicitud.getDetalles().size()))
                .toList();
    }

    @PostMapping
    public ResponseEntity<SolicitudResponse> crearSolicitud(
            @Valid @RequestBody CrearSolicitudRequest request,
            @AuthenticationPrincipal Usuario usuario) {
        SolicitudDistribucion solicitud = new SolicitudDistribucion();
        solicitud.setDestino(request.destino());
        solicitud.setObservacion(request.observacion());
        solicitud.setResponsable(usuario.getNombres() + " " + usuario.getApellidos());

        List<LineaItemSolicitudDTO> lineas = request.lineas().stream()
                .map(linea -> new LineaItemSolicitudDTO(
                        linea.idProducto(), linea.cantidad(), linea.observacion()))
                .toList();

        SolicitudDistribucion registrada = solicitudService.registrar(solicitud, lineas);
        SolicitudResponse response = new SolicitudResponse(
                registrada.getIdSolicitud(),
                registrada.getCodigoSolicitud(),
                registrada.getDestino(),
                registrada.getResponsable(),
                registrada.getFechaSolicitud(),
                registrada.getEstado(),
                lineas.size());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @ExceptionHandler(ReglaNegocioException.class)
    public ResponseEntity<ApiError> manejarReglaNegocio(ReglaNegocioException exception) {
        return ResponseEntity.badRequest().body(new ApiError(exception.getMessage()));
    }

    public record CrearSolicitudRequest(
            @NotBlank @Size(max = 200) String destino,
            @Size(max = 2000) String observacion,
            @NotEmpty @Size(max = 100) List<@Valid LineaSolicitudRequest> lineas) {}

    public record LineaSolicitudRequest(
            @NotNull @Positive Long idProducto,
            @NotNull @Positive Long cantidad,
            @Size(max = 2000) String observacion) {}

    public record SolicitudResponse(
            Long id,
            String codigo,
            String destino,
            String responsable,
            OffsetDateTime fechaSolicitud,
            EstadoSolicitud estado,
            int cantidadLineas) {}

    public record ApiError(String error) {}
}
