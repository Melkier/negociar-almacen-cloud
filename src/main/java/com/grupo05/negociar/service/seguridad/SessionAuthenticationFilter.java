package com.grupo05.negociar.service.seguridad;

import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import com.grupo05.negociar.repository.seguridad.UsuarioRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
public class SessionAuthenticationFilter extends OncePerRequestFilter {

    private final UsuarioRepository usuarioRepository;

    public SessionAuthenticationFilter(UsuarioRepository usuarioRepository) {
        this.usuarioRepository = usuarioRepository;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length()).startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        Object sessionPrincipal = session == null ? null : session.getAttribute("usuarioLogueado");

        if (sessionPrincipal instanceof Usuario usuarioEnSesion) {
            Usuario usuario = usuarioEnSesion.getIdUsuario() == null
                    ? null
                    : usuarioRepository.findByIdWithRol(usuarioEnSesion.getIdUsuario()).orElse(null);
            if (usuario == null
                    || !Boolean.TRUE.equals(usuario.getEstado())
                    || usuario.getRol() == null
                    || !Boolean.TRUE.equals(usuario.getRol().getEstado())) {
                session.invalidate();
            } else {
                session.setAttribute("usuarioLogueado", usuario);
                var authentication = new UsernamePasswordAuthenticationToken(
                        usuario,
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + usuario.getRol().getNombre())));
                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(authentication);
                SecurityContextHolder.setContext(context);
            }
        } else if (session != null && sessionPrincipal != null) {
            session.invalidate();
        }

        filterChain.doFilter(request, response);
    }
}
