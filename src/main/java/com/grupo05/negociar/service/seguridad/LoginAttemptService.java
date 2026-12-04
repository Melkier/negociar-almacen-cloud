package com.grupo05.negociar.service.seguridad;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

@Service
public class LoginAttemptService {

    private static final int MAX_TRACKED_ADDRESSES = 10_000;

    private final int maxFailures;
    private final long windowSeconds;
    private final Map<String, AttemptWindow> attemptsByAddress = new HashMap<>();

    public LoginAttemptService(
            @Value("${app.auth.login.max-failures}") int maxFailures,
            @Value("${app.auth.login.window-seconds}") long windowSeconds) {
        if (maxFailures < 1 || windowSeconds < 1) {
            throw new IllegalArgumentException("La configuración de límite de intentos debe ser positiva");
        }
        this.maxFailures = maxFailures;
        this.windowSeconds = windowSeconds;
    }

    public synchronized void verificarPermitido(String remoteAddress) {
        String address = normalizarDireccion(remoteAddress);
        long ahora = Instant.now().getEpochSecond();
        limpiarVentanasVencidas(ahora);
        AttemptWindow ventana = attemptsByAddress.get(address);
        if (ventana != null && ventana.blockedUntilEpochSecond() > ahora) {
            throw new ReglaNegocioException("Demasiados intentos fallidos. Inténtalo más tarde.");
        }
    }

    public synchronized void registrarFallo(String remoteAddress) {
        String address = normalizarDireccion(remoteAddress);
        long ahora = Instant.now().getEpochSecond();
        limpiarVentanasVencidas(ahora);

        AttemptWindow actual = attemptsByAddress.get(address);
        if (actual == null || actual.windowStartedEpochSecond() + windowSeconds <= ahora) {
            actual = new AttemptWindow(ahora, 0, 0);
        }

        int fallos = actual.failures() + 1;
        long bloqueo = fallos >= maxFailures ? ahora + windowSeconds : 0;
        attemptsByAddress.put(address, new AttemptWindow(actual.windowStartedEpochSecond(), fallos, bloqueo));
        if (attemptsByAddress.size() > MAX_TRACKED_ADDRESSES) {
            Iterator<String> addresses = attemptsByAddress.keySet().iterator();
            if (addresses.hasNext()) {
                addresses.next();
                addresses.remove();
            }
        }
    }

    public synchronized void registrarExito(String remoteAddress) {
        attemptsByAddress.remove(normalizarDireccion(remoteAddress));
    }

    private void limpiarVentanasVencidas(long ahora) {
        attemptsByAddress.entrySet().removeIf(entry ->
                entry.getValue().blockedUntilEpochSecond() <= ahora
                        && entry.getValue().windowStartedEpochSecond() + windowSeconds <= ahora);
    }

    private String normalizarDireccion(String remoteAddress) {
        return remoteAddress == null || remoteAddress.isBlank() ? "unknown" : remoteAddress;
    }

    private record AttemptWindow(long windowStartedEpochSecond, int failures, long blockedUntilEpochSecond) {}
}
