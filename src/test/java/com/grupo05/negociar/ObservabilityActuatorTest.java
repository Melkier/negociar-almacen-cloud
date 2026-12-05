package com.grupo05.negociar;

import com.grupo05.negociar.repository.seguridad.UsuarioRepository;
import com.grupo05.negociar.service.seguridad.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.emptyString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.metrics.scrape-token=isolated-test-metrics-token-at-least-32",
        "app.jwt.secret=test-secret-with-at-least-32-characters",
        "app.seed.admin-password=Test-Admin-2026!",
        "app.seed.operator-password=Test-Operador-2026!"
})
@AutoConfigureMockMvc
class ObservabilityActuatorTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private JwtService jwtService;

    @Test
    void healthEndpointReturnsUpAndGeneratesCorrelationHeader() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", not(emptyString())))
                .andExpect(content().string(containsString("\"status\":\"UP\"")));
    }

    @Test
    void healthEndpointEchoesClientRequestId() throws Exception {
        mockMvc.perform(get("/actuator/health").header("X-Request-Id", "trace-demo-001"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", "trace-demo-001"));
    }

    @Test
    void prometheusEndpointExposesNegociarAndJvmMetrics() throws Exception {
        mockMvc.perform(get("/actuator/prometheus")
                        .header("Authorization", "Bearer isolated-test-metrics-token-at-least-32"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("negociar_auth_login_total")))
                .andExpect(content().string(containsString("negociar_movimientos_total")))
                .andExpect(content().string(containsString("jvm_memory_used_bytes")));
    }

    @Test
    void scrapeTokenIsEnforcedAndScopedToPrometheus() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/prometheus")
                        .header("Authorization", "Bearer token-incorrecto"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/metrics")
                        .header("Authorization", "Bearer isolated-test-metrics-token-at-least-32"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void actuatorMetricsRequiresAdminAuthentication() throws Exception {
        mockMvc.perform(get("/actuator/metrics"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void actuatorMetricsAllowsAdminJwt() throws Exception {
        var admin = usuarioRepository.findByCorreo("admin@negociar.com").orElseThrow();
        String token = jwtService.crearToken(admin);
        mockMvc.perform(get("/actuator/metrics").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("negociar.auth.login.total")));
    }

    @Test
    void actuatorInfoEndpointIsAccessible() throws Exception {
        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("NEGOCIAR")));
    }

    @Test
    void webLoginIncrementsPrometheusLoginCounter() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String loginHtml = mockMvc.perform(get("/login").session(session))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        Matcher matcher = Pattern.compile("name=\"_csrf\"[^>]*value=\"([^\"]+)\"").matcher(loginHtml);
        String csrf = matcher.find() ? matcher.group(1) : "";

        mockMvc.perform(post("/login").session(session)
                        .param("_csrf", csrf)
                        .param("correo", "admin@negociar.com")
                        .param("password", "Test-Admin-2026!"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/inicio"));

        mockMvc.perform(get("/actuator/prometheus")
                        .header("Authorization", "Bearer isolated-test-metrics-token-at-least-32"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("outcome=\"success\"")));
    }
}
