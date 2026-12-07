package com.grupo05.negociar.common.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.slf4j.event.Level;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Filtro de trazabilidad HTTP que asigna un requestId/traceId por solicitud en MDC
 * y registra latencia y estado HTTP en formato estructurado.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestCorrelationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RequestCorrelationFilter.class);
    public static final String HEADER_REQUEST_ID = "X-Request-Id";
    private static final String MDC_REQUEST_ID = "requestId";
    private static final String MDC_TRACE_ID = "traceId";

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        long startNanos = System.nanoTime();
        String requestId = sanitizarRequestId(request.getHeader(HEADER_REQUEST_ID));
        if (requestId == null) {
            requestId = UUID.randomUUID().toString();
        }
        MDC.put(MDC_REQUEST_ID, requestId);
        MDC.put(MDC_TRACE_ID, requestId);
        response.setHeader(HEADER_REQUEST_ID, requestId);

        boolean completed = false;
        try {
            filterChain.doFilter(request, response);
            completed = true;
        } finally {
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            String path = request.getRequestURI();
            if (!esRecursoEstatico(path)) {
                int status = completed ? response.getStatus() : 500;
                Level level = status >= 500 ? Level.ERROR : status >= 400 ? Level.WARN : Level.INFO;
                log.atLevel(level).addKeyValue("event.severity", status >= 500 ? "ERROR" : status >= 400 ? "WARNING" : "INFO")
                        .log("http_request method={} path={} status={} durationMs={} remoteAddr={} requestId={}",
                        request.getMethod(), path, status, durationMs,
                        request.getRemoteAddr(), requestId);
            }
            MDC.remove(MDC_REQUEST_ID);
            MDC.remove(MDC_TRACE_ID);
        }
    }

    private String sanitizarRequestId(String valor) {
        if (valor == null) {
            return null;
        }
        String limpio = valor.trim();
        if (limpio.isEmpty() || limpio.length() > 64) {
            return null;
        }
        for (int i = 0; i < limpio.length(); i++) {
            char c = limpio.charAt(i);
            boolean valido = (c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '-' || c == '_' || c == '.';
            if (!valido) {
                return null;
            }
        }
        return limpio;
    }

    private boolean esRecursoEstatico(String path) {
        return path != null && (path.startsWith("/css/")
                || path.startsWith("/js/")
                || path.startsWith("/images/")
                || "/favicon.ico".equals(path));
    }
}
