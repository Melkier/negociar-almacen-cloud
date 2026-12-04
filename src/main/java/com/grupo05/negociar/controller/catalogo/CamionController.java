package com.grupo05.negociar.controller.catalogo;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.model.entidades.catalogo.Camion;
import com.grupo05.negociar.service.catalogo.CamionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/camiones")
@RequiredArgsConstructor
public class CamionController {

    private final CamionService camionService;

    @GetMapping
    public String listar(Model model) {
        model.addAttribute("camiones", camionService.listarTodos());
        model.addAttribute("camion", new Camion());
        return "catalogo/camiones";
    }

    @PostMapping("/guardar")
    public String guardar(@ModelAttribute Camion camion, RedirectAttributes flash) {
        try {
            camionService.registrar(camion);
            flash.addFlashAttribute("exito", "Camión registrado");
        } catch (ReglaNegocioException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/camiones";
    }

    @PostMapping("/cambiar-estado/{id}")
    public String cambiarEstado(@PathVariable Long id,
                                @RequestParam boolean estado,
                                RedirectAttributes flash) {
        try {
            camionService.cambiarEstado(id, estado);
            flash.addFlashAttribute("exito", "Estado del camión actualizado");
        } catch (ReglaNegocioException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/camiones";
    }
}
