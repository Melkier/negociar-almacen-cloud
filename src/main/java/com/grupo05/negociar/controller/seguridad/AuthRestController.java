package com.grupo05.negociar.controller.seguridad;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.common.observability.NegociarMetrics;
import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import com.grupo05.negociar.service.seguridad.JwtService;
import com.grupo05.negociar.service.seguridad.LoginAttemptService;
import com.grupo05.negociar.service.seguridad.UsuarioService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthRestController {

    private static final Logger log = LoggerFactory.getLogger(AuthRestController.class);

    private final UsuarioService usuarioService;
    private final JwtService jwtService;
    private final LoginAttemptService loginAttemptService;
    private final NegociarMetrics negociarMetrics;

    @PostMapping("/login")
    public ResponseEntity<?> iniciarSesion(
            @Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        String remoteAddress = httpRequest.getRemoteAddr();
        try {
            loginAttemptService.verificarPermitido(remoteAddress);
        } catch (ReglaNegocioException e) {
            negociarMetrics.registrarLoginBloqueado();
            log.warn("auth_login_rate_limited remoteAddr={}", remoteAddress);
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(new ApiError("Demasiados intentos fallidos. Inténtalo más tarde."));
        }

        try {
            Usuario usuario = usuarioService.autenticar(request.correo(), request.password());
            loginAttemptService.registrarExito(remoteAddress);
            negociarMetrics.registrarLoginExito();
            log.info("auth_login_success userId={} role={} remoteAddr={}",
                    usuario.getIdUsuario(), usuario.getRol().getNombre(), remoteAddress);
            AuthResponse respuesta = new AuthResponse(
                    jwtService.crearToken(usuario),
                    "Bearer",
                    jwtService.getExpirationSeconds(),
                    new UserInfo(
                            usuario.getIdUsuario(),
                            usuario.getNombres(),
                            usuario.getApellidos(),
                            usuario.getCorreo(),
                            usuario.getRol().getNombre()));
            return ResponseEntity.ok(respuesta);
        } catch (ReglaNegocioException e) {
            loginAttemptService.registrarFallo(remoteAddress);
            negociarMetrics.registrarLoginFallo();
            log.warn("auth_login_failure remoteAddr={}", remoteAddress);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new ApiError("Usuario o contraseña incorrectos"));
        }
    }

    @GetMapping("/me")
    public ResponseEntity<?> perfil(@RequestHeader(value = "Authorization", required = false) String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            return noAutorizado();
        }

        try {
            JwtService.Claims claims = jwtService.validarToken(authorization.substring(7));
            Usuario usuario = usuarioService.obtenerPorId(claims.userId());
            if (!Boolean.TRUE.equals(usuario.getEstado())
                    || usuario.getRol() == null
                    || !Boolean.TRUE.equals(usuario.getRol().getEstado())) {
                return noAutorizado();
            }
            return ResponseEntity.ok(new ProfileResponse(
                    usuario.getIdUsuario(), usuario.getCorreo(), usuario.getNombres(), usuario.getApellidos()));
        } catch (ReglaNegocioException e) {
            return noAutorizado();
        }
    }

    private ResponseEntity<ApiError> noAutorizado() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ApiError("Token inválido o expirado"));
    }

    public record LoginRequest(
            @NotBlank @Email @Size(max = 150) String correo,
            @NotBlank @Size(max = 256) String password) {}

    public record AuthResponse(String accessToken, String tokenType, long expiresIn, UserInfo user) {}

    public record UserInfo(Long id, String nombres, String apellidos, String correo, String rol) {}

    public record ProfileResponse(Long id, String correo, String nombres, String apellidos) {}

    public record ApiError(String error) {}
}
