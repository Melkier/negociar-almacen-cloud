package com.grupo05.negociar;

import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import com.grupo05.negociar.repository.seguridad.UsuarioRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.jwt.secret=test-secret-with-at-least-32-characters",
        "app.seed.admin-password=Test-Admin-2026!",
        "app.seed.operator-password=Test-Operador-2026!"
})
@AutoConfigureMockMvc
class SessionSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Test
    void protectedCatalogRoutesRedirectUnauthenticatedVisitorsToLogin() throws Exception {
        mockMvc.perform(get("/productos"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void warehouseSessionCannotOpenAdminDashboard() throws Exception {
        Usuario warehouseUser = usuarioRepository.findByCorreo("almacen@negociar.com").orElse(null);
        assertNotNull(warehouseUser);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("usuarioLogueado", warehouseUser);

        mockMvc.perform(get("/inicio").session(session))
                .andExpect(status().isForbidden());
    }
}
