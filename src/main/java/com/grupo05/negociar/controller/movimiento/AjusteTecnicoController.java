package com.grupo05.negociar.controller.movimiento;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import com.grupo05.negociar.service.movimiento.AjusteTecnicoService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/ajustes")
@RequiredArgsConstructor
public class AjusteTecnicoController {

    private final AjusteTecnicoService ajusteTecnicoService;
    private final com.grupo05.negociar.service.inventario.ExistenciaService existenciaService;
    private final com.grupo05.negociar.service.seguridad.UsuarioService usuarioService;

    @GetMapping
    public String listar(Model model) {
        model.addAttribute("ajustes", ajusteTecnicoService.listarTodos());
        model.addAttribute("pendientes", ajusteTecnicoService.listarPendientes());
        return "movimiento/ajustes";
    }

    @GetMapping("/solicitar")
    public String formularioSolicitar(Model model) {
        model.addAttribute("existencias", existenciaService.listarTodas());
        return "movimiento/ajuste-form";
    }

    @PostMapping("/guardar")
    public String guardar(@RequestParam Long idExistencia,
                          @RequestParam long cantidadConteo,
                          @RequestParam String motivo,
                          @RequestParam(required = false) String observacion,
                          HttpSession session,
                          RedirectAttributes flash) {
        try {
            Usuario usuario = (Usuario) session.getAttribute("usuarioLogueado");
            ajusteTecnicoService.solicitar(idExistencia, cantidadConteo, motivo,
                    observacion, usuario.getIdUsuario());
            flash.addFlashAttribute("exito", "Solicitud registrada. Otro administrador debe aprobarla desde su sesión.");
        } catch (ReglaNegocioException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/ajustes";
    }

    @PostMapping("/{id}/aprobar")
    public String aprobar(@PathVariable Long id, HttpSession session, RedirectAttributes flash) {
        Usuario usuario = (Usuario) session.getAttribute("usuarioLogueado");
        try {
            ajusteTecnicoService.aprobar(id, usuario.getIdUsuario());
            flash.addFlashAttribute("exito", "Ajuste aprobado y aplicado");
        } catch (ReglaNegocioException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/ajustes";
    }
}
