package com.grupo05.negociar.service.seguridad;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.model.entidades.seguridad.Rol;
import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtServiceTest {

    @Test
    void createsAndValidatesTokenAndRejectsTampering() {
        JwtService jwtService = new JwtService(
                new ObjectMapper(),
                "test-secret-with-at-least-32-characters",
                3600);
        Rol rol = new Rol();
        rol.setNombre("USUARIO");
        Usuario usuario = new Usuario();
        usuario.setIdUsuario(42L);
        usuario.setCorreo("persona@negociar.com");
        usuario.setRol(rol);

        String token = jwtService.crearToken(usuario);
        JwtService.Claims claims = jwtService.validarToken(token);

        assertEquals(42L, claims.userId());
        assertEquals("persona@negociar.com", claims.correo());
        assertThrows(ReglaNegocioException.class, () -> jwtService.validarToken(token + "x"));
    }

    @Test
    void rejectsMissingAndOversizedTokens() {
        JwtService jwtService = new JwtService(
                new ObjectMapper(),
                "test-secret-with-at-least-32-characters",
                3600);

        assertThrows(ReglaNegocioException.class, () -> jwtService.validarToken(null));
        assertThrows(ReglaNegocioException.class, () -> jwtService.validarToken("a".repeat(8193)));
    }
}
