package com.grupo05.negociar.service.seguridad;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LoginAttemptServiceTest {

    @Test
    void temporarilyBlocksAddressAfterConfiguredFailedAttempts() {
        LoginAttemptService service = new LoginAttemptService(2, 900);
        service.verificarPermitido("192.0.2.10");
        service.registrarFallo("192.0.2.10");
        service.registrarFallo("192.0.2.10");

        assertThrows(ReglaNegocioException.class, () -> service.verificarPermitido("192.0.2.10"));

        service.registrarExito("192.0.2.10");
        assertDoesNotThrow(() -> service.verificarPermitido("192.0.2.10"));
    }
}
