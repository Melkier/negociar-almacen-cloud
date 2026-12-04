package com.grupo05.negociar.service.seguridad;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import com.grupo05.negociar.repository.seguridad.UsuarioRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.Map;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UsuarioRepository usuarioRepository;
    private final ObjectMapper objectMapper;

    public JwtAuthenticationFilter(
            JwtService jwtService, UsuarioRepository usuarioRepository, ObjectMapper objectMapper) {
        this.jwtService = jwtService;
        this.usuarioRepository = usuarioRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if ("/api/auth/login".equals(path)) {
            return true;
        }
        if (path.startsWith("/api/")) {
            return false;
        }
        return !(path.startsWith("/actuator/")
                && !path.equals("/actuator/health")
                && !path.startsWith("/actuator/health/")
                && !path.equals("/actuator/info")
                && !path.equals("/actuator/prometheus"));
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !authorization.startsWith("Bearer ") || authorization.length() <= 7) {
            responderNoAutorizado(response);
            return;
        }

        JwtService.Claims claims;
        Usuario usuario;
        try {
            claims = jwtService.validarToken(authorization.substring(7));
            usuario = usuarioRepository.findByIdWithRol(claims.userId()).orElse(null);
        } catch (ReglaNegocioException e) {
            responderNoAutorizado(response);
            return;
        }

        if (usuario == null
                || !usuario.getCorreo().equalsIgnoreCase(claims.correo())
                || !Boolean.TRUE.equals(usuario.getEstado())
                || usuario.getRol() == null
                || !Boolean.TRUE.equals(usuario.getRol().getEstado())) {
            responderNoAutorizado(response);
            return;
        }

        var autenticacion = new UsernamePasswordAuthenticationToken(
                usuario,
                null,
                java.util.List.of(new SimpleGrantedAuthority("ROLE_" + usuario.getRol().getNombre())));
        SecurityContextHolder.getContext().setAuthentication(autenticacion);
        filterChain.doFilter(request, response);
    }

    private void responderNoAutorizado(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), Map.of("error", "Token inválido o expirado"));
    }
}
