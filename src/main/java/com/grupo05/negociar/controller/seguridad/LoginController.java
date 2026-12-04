package com.grupo05.negociar.controller.seguridad;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.common.observability.NegociarMetrics;
import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import com.grupo05.negociar.service.seguridad.LoginAttemptService;
import com.grupo05.negociar.service.seguridad.UsuarioService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.validation.BindingResult;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequiredArgsConstructor
public class LoginController {

    private static final Logger log = LoggerFactory.getLogger(LoginController.class);

    private final UsuarioService usuarioService;
    private final LoginAttemptService loginAttemptService;
    private final NegociarMetrics negociarMetrics;

    @GetMapping("/login")
    public String mostrarLogin() {
        return "login";
    }

    @GetMapping("/registro")
    public String mostrarRegistro(Model model) {
        if (!model.containsAttribute("registroForm")) {
            model.addAttribute("registroForm", new RegistroForm());
        }
        return "registro";
    }

    @PostMapping("/registro")
    public String registrar(@Valid @ModelAttribute("registroForm") RegistroForm form,
                            BindingResult bindingResult,
                            RedirectAttributes flash) {
        if (bindingResult.hasErrors()) {
            flash.addFlashAttribute("error", bindingResult.getAllErrors().getFirst().getDefaultMessage());
            form.setPassword(null);
            flash.addFlashAttribute("registroForm", form);
            return "redirect:/registro";
        }

        Usuario usuario = new Usuario();
        usuario.setNombres(form.getNombres());
        usuario.setApellidos(form.getApellidos());
        usuario.setCorreo(form.getCorreo());
        usuario.setDni(form.getDni());
        usuario.setPasswordHash(form.getPassword());
        try {
            usuarioService.registrarCuenta(usuario);
            flash.addFlashAttribute("exito", "Cuenta creada. Ya puedes iniciar sesión.");
            return "redirect:/login";
        } catch (ReglaNegocioException e) {
            flash.addFlashAttribute("error", e.getMessage());
            form.setPassword(null);
            flash.addFlashAttribute("registroForm", form);
            return "redirect:/registro";
        }
    }

    @PostMapping("/login")
    public String autenticar(@RequestParam String correo,
                             @RequestParam String password,
                             HttpServletRequest request,
                             RedirectAttributes flash) {
        String remoteAddress = request.getRemoteAddr();
        try {
            loginAttemptService.verificarPermitido(remoteAddress);
        } catch (ReglaNegocioException e) {
            negociarMetrics.registrarLoginBloqueado();
            log.warn("auth_web_login_rate_limited remoteAddr={}", remoteAddress);
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/login";
        }

        try {
            Usuario usuario = usuarioService.autenticar(correo, password);
            loginAttemptService.registrarExito(remoteAddress);
            negociarMetrics.registrarLoginExito();
            log.info("auth_web_login_success userId={} role={} remoteAddr={}",
                    usuario.getIdUsuario(), usuario.getRol().getNombre(), remoteAddress);
            HttpSession sessionAnterior = request.getSession(false);
            if (sessionAnterior != null) {
                sessionAnterior.invalidate();
            }
            request.getSession(true).setAttribute("usuarioLogueado", usuario);
            return "ALMACENERO".equals(usuario.getRol().getNombre())
                    ? "redirect:/pickings"
                    : "redirect:/inicio";
        } catch (ReglaNegocioException e) {
            loginAttemptService.registrarFallo(remoteAddress);
            negociarMetrics.registrarLoginFallo();
            log.warn("auth_web_login_failure remoteAddr={}", remoteAddress);
            flash.addFlashAttribute("error", "Usuario o contraseña incorrectos");
            return "redirect:/login";
        }
    }

    @PostMapping("/logout")
    public String cerrarSesion(HttpSession session) {
        if (session != null) {
            session.invalidate();
        }
        return "redirect:/login";
    }
}
