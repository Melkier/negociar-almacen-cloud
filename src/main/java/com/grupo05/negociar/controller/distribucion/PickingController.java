package com.grupo05.negociar.controller.distribucion;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.model.entidades.distribucion.Picking;
import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import com.grupo05.negociar.model.enums.EstadoPicking;
import com.grupo05.negociar.repository.seguridad.UsuarioRepository;
import com.grupo05.negociar.service.catalogo.CamionService;
import com.grupo05.negociar.service.distribucion.PickingService;
import com.grupo05.negociar.service.inventario.ExistenciaService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.math.BigDecimal;

@Controller
@RequestMapping("/pickings")
@RequiredArgsConstructor
public class PickingController {

    private final PickingService pickingService;
    private final ExistenciaService existenciaService;
    private final UsuarioRepository usuarioRepository;
    private final CamionService camionService;

    @GetMapping
    public String listar(Model model, HttpSession session) {
        Usuario usuario = usuarioActual(session);
        boolean esAdmin = esAdmin(usuario);
        List<Picking> pickings = pickingService.listarTodos();
        if (!esAdmin) {
            pickings = pickings.stream()
                    .filter(picking -> estaAsignado(picking, usuario))
                    .toList();
        }
        model.addAttribute("pickings", pickings.stream()
                .filter(picking -> picking.getEstado() != EstadoPicking.COMPLETADO
                        && picking.getEstado() != EstadoPicking.CONFIRMADO
                        && picking.getEstado() != EstadoPicking.DESPACHADO_PARCIAL)
                .toList());
        model.addAttribute("despachosPendientes", pickings.stream()
                .filter(picking -> picking.getEstado() == EstadoPicking.COMPLETADO)
                .toList());
        model.addAttribute("despachosRealizados", pickings.stream()
                .filter(picking -> picking.getEstado() == EstadoPicking.CONFIRMADO
                        || picking.getEstado() == EstadoPicking.DESPACHADO_PARCIAL)
                .toList());
        model.addAttribute("esAdmin", esAdmin);
        model.addAttribute("esAlmacenero", esAlmacenero(usuario));
        if (esAdmin) {
            model.addAttribute("operadores", listarOperadoresActivos());
        }
        return "distribucion/pickings";
    }

    @PostMapping("/crear")
    public String crear(@RequestParam Long idSolicitud,
                        @RequestParam String correoOperador,
                        HttpSession session,
                        RedirectAttributes flash) {
        exigirAdmin(usuarioActual(session));
        try {
            Usuario operador = obtenerOperadorActivo(correoOperador);
            pickingService.crearPicking(idSolicitud, operador.getCorreo());
            flash.addFlashAttribute("exito", "Picking creado y asignado a " + operador.getCorreo());
        } catch (ReglaNegocioException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/pickings";
    }

    @GetMapping("/{id}")
    public String detalle(@PathVariable Long id, Model model, HttpSession session) {
        Usuario usuario = usuarioActual(session);
        Picking picking = obtenerPickingAutorizado(id, usuario);
        List<Long> productosSolicitados = picking.getSolicitud().getDetalles().stream()
                .map(detalle -> detalle.getProducto().getIdProducto())
                .toList();
        model.addAttribute("picking", picking);
        model.addAttribute("progresoLineas", pickingService.obtenerProgresoLineas(id));
        model.addAttribute("existencias", existenciaService.listarTodas().stream()
                .filter(existencia -> productosSolicitados.contains(existencia.getProducto().getIdProducto()))
                .filter(existencia -> existencia.getStockDisponible() > 0)
                .filter(existencia -> Boolean.TRUE.equals(existencia.getLote().getEstado()))
                .filter(existencia -> !com.grupo05.negociar.common.config.FechaNegocio.vencido(existencia.getLote().getFechaVencimiento()))
                .toList());
        if (picking.getEstado() == EstadoPicking.COMPLETADO) {
            prepararDatosDespacho(model, picking, esAdmin(usuario));
        }
        model.addAttribute("esAdmin", esAdmin(usuario));
        model.addAttribute("esAlmacenero", esAlmacenero(usuario));
        return "distribucion/picking-detalle";
    }

    @PostMapping("/{id}/aceptar")
    public String aceptar(@PathVariable Long id, HttpSession session, RedirectAttributes flash) {
        exigirAlmaceneroAsignado(id, usuarioActual(session));
        try {
            pickingService.aceptarPicking(id);
            flash.addFlashAttribute("exito", "Picking aceptado. Ya puedes iniciar la recolección");
        } catch (ReglaNegocioException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/pickings/" + id;
    }

    @PostMapping("/{id}/recoger")
    public String recoger(@PathVariable Long id,
                          @RequestParam Long idDetalleSolicitud,
                          @RequestParam Long idExistencia,
                          @RequestParam(required = false) Long cantidadRecogida,
                          HttpSession session,
                          RedirectAttributes flash) {
        exigirAlmaceneroAsignado(id, usuarioActual(session));
        if (cantidadRecogida == null || cantidadRecogida <= 0) {
            flash.addFlashAttribute("error", "Ingresa una cantidad mayor a cero para registrar la recogida");
            return "redirect:/pickings/" + id;
        }
        try {
            pickingService.registrarRecogidaYReserva(id, idDetalleSolicitud, idExistencia, cantidadRecogida);
            flash.addFlashAttribute("exito", "Recogida registrada");
        } catch (ReglaNegocioException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/pickings/" + id;
    }

    private void prepararDatosDespacho(Model model, Picking picking, boolean esAdmin) {
        try {
            BigDecimal peso = pickingService.calcularPesoDespacho(picking.getIdPicking());
            model.addAttribute("pesoDespachoEstimado", peso);
            if (esAdmin) {
                model.addAttribute("camionesCompatibles", camionService.listarActivos().stream()
                        .filter(camion -> camion.getCapacidadCargaKg().compareTo(peso) >= 0)
                        .toList());
            }

            var camion = picking.getCamion();
            if (camion == null) {
                model.addAttribute("avisoCamion", "Pendiente de asignación de camión por el administrador.");
            } else if (!Boolean.TRUE.equals(camion.getEstado())) {
                model.addAttribute("avisoCamion", "El camión asignado está inactivo. Se necesita otra asignación.");
            } else if (camion.getCapacidadCargaKg().compareTo(peso) < 0) {
                model.addAttribute("avisoCamion", "El camión asignado no tiene capacidad suficiente. Se necesita otra asignación.");
            } else {
                model.addAttribute("despachoHabilitado", true);
            }
        } catch (ReglaNegocioException e) {
            model.addAttribute("errorPesoDespacho", e.getMessage());
        }
    }

    @PostMapping("/{id}/asignar-camion")
    public String asignarCamion(@PathVariable Long id,
                                @RequestParam(required = false) Long idCamion,
                                HttpSession session,
                                RedirectAttributes flash) {
        exigirAdmin(usuarioActual(session));
        try {
            pickingService.asignarCamion(id, idCamion);
            flash.addFlashAttribute("exito", "Camión asignado al despacho");
        } catch (ReglaNegocioException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/pickings/" + id;
    }

    @PostMapping("/{id}/despachar")
    public String despachar(@PathVariable Long id,
                            @RequestParam String direccionDespacho,
                            @RequestParam(required = false) Long idCamionConfirmado,
                            HttpSession session,
                            RedirectAttributes flash) {
        Usuario usuario = usuarioActual(session);
        Picking picking = exigirAlmaceneroAsignado(id, usuario);
        try {
            if (picking.getEstado() != EstadoPicking.COMPLETADO) {
                throw new ReglaNegocioException("Completa el picking antes de confirmar el despacho");
            }
            pickingService.confirmarDespacho(
                    id, usuario.getIdUsuario(), direccionDespacho, idCamionConfirmado);
            flash.addFlashAttribute("exito", "Despacho confirmado");
        } catch (ReglaNegocioException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/pickings/" + id;
        }
        return "redirect:/pickings#despachos";
    }

    @PostMapping("/{id}/completar")
    public String completar(@PathVariable Long id,
                            @RequestParam(defaultValue = "false") boolean permitirParcial,
                            HttpSession session,
                            RedirectAttributes flash) {
        exigirAlmaceneroAsignado(id, usuarioActual(session));
        try {
            pickingService.completarPicking(id, permitirParcial);
            flash.addFlashAttribute("exito", permitirParcial
                    ? "Picking parcial cerrado y enviado a despachos pendientes"
                    : "Picking completo y enviado a despachos pendientes");
        } catch (ReglaNegocioException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/pickings/" + id;
        }
        return "redirect:/pickings#despachos";
    }

    @PostMapping("/{id}/liberar")
    public String liberar(@PathVariable Long id, HttpSession session, RedirectAttributes flash) {
        exigirAdmin(usuarioActual(session));
        try {
            pickingService.liberarReservas(id);
            flash.addFlashAttribute("exito", "Reservas liberadas");
        } catch (ReglaNegocioException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/pickings/" + id;
    }

    @PostMapping("/{id}/asignar")
    public String asignar(@PathVariable Long id,
                          @RequestParam String correoOperador,
                          HttpSession session,
                          RedirectAttributes flash) {
        exigirAdmin(usuarioActual(session));
        try {
            Usuario operador = obtenerOperadorActivo(correoOperador);
            pickingService.asignarResponsable(id, operador.getCorreo());
            flash.addFlashAttribute("exito", "Responsable asignado: " + operador.getCorreo());
        } catch (ReglaNegocioException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/pickings";
    }

    private Picking obtenerPickingAutorizado(Long id, Usuario usuario) {
        Picking picking = pickingService.obtenerPorId(id);
        if (!esAdmin(usuario) && !estaAsignado(picking, usuario)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return picking;
    }

    private Picking exigirAlmaceneroAsignado(Long id, Usuario usuario) {
        if (!esAlmacenero(usuario)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return obtenerPickingAutorizado(id, usuario);
    }

    private Usuario obtenerOperadorActivo(String correo) {
        if (correo == null || correo.isBlank()) {
            throw new ReglaNegocioException("Selecciona un almacenero responsable");
        }
        Usuario operador = usuarioRepository.findByCorreo(correo.trim().toLowerCase())
                .filter(usuario -> Boolean.TRUE.equals(usuario.getEstado())
                        && usuario.getRol() != null
                        && "ALMACENERO".equals(usuario.getRol().getNombre())
                        && Boolean.TRUE.equals(usuario.getRol().getEstado()))
                .orElseThrow(() -> new ReglaNegocioException("Solo se puede asignar un almacenero activo"));
        return operador;
    }

    private List<Usuario> listarOperadoresActivos() {
        return usuarioRepository.findByEstadoTrue().stream()
                .filter(usuario -> usuario.getRol() != null
                        && "ALMACENERO".equals(usuario.getRol().getNombre())
                        && Boolean.TRUE.equals(usuario.getRol().getEstado()))
                .toList();
    }

    private Usuario usuarioActual(HttpSession session) {
        Object usuario = session.getAttribute("usuarioLogueado");
        if (usuario instanceof Usuario usuarioLogueado) {
            return usuarioLogueado;
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    private boolean esAdmin(Usuario usuario) {
        return usuario.getRol() != null && "ADMIN".equals(usuario.getRol().getNombre());
    }

    private boolean esAlmacenero(Usuario usuario) {
        return usuario.getRol() != null && "ALMACENERO".equals(usuario.getRol().getNombre());
    }

    private boolean estaAsignado(Picking picking, Usuario usuario) {
        return esAlmacenero(usuario)
                && picking.getResponsable() != null
                && picking.getResponsable().equalsIgnoreCase(usuario.getCorreo());
    }

    private void exigirAdmin(Usuario usuario) {
        if (!esAdmin(usuario)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }
}
