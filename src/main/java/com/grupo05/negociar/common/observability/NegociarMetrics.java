package com.grupo05.negociar.common.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/**
 * Métricas de negocio y seguridad expuestas vía Micrometer/Prometheus.
 */
@Component
public class NegociarMetrics {

    private final Counter loginExito;
    private final Counter loginFallo;
    private final Counter loginBloqueado;
    private final Counter movimientoEntrada;
    private final Counter movimientoSalida;
    private final Counter ajusteSolicitado;
    private final Counter ajusteAprobado;
    private final Counter pickingDespachado;

    public NegociarMetrics(MeterRegistry registry) {
        this.loginExito = Counter.builder("negociar.auth.login.total")
                .description("Total de autenticaciones API por resultado")
                .tag("outcome", "success")
                .register(registry);
        this.loginFallo = Counter.builder("negociar.auth.login.total")
                .description("Total de autenticaciones API por resultado")
                .tag("outcome", "failure")
                .register(registry);
        this.loginBloqueado = Counter.builder("negociar.auth.login.total")
                .description("Total de autenticaciones API por resultado")
                .tag("outcome", "rate_limited")
                .register(registry);
        this.movimientoEntrada = Counter.builder("negociar.movimientos.total")
                .description("Total de movimientos de inventario confirmados por tipo")
                .tag("tipo", "ENTRADA")
                .register(registry);
        this.movimientoSalida = Counter.builder("negociar.movimientos.total")
                .description("Total de movimientos de inventario confirmados por tipo")
                .tag("tipo", "SALIDA")
                .register(registry);
        this.ajusteSolicitado = Counter.builder("negociar.ajustes.total")
                .description("Total de solicitudes y aprobaciones de ajuste técnico")
                .tag("accion", "solicitado")
                .register(registry);
        this.ajusteAprobado = Counter.builder("negociar.ajustes.total")
                .description("Total de solicitudes y aprobaciones de ajuste técnico")
                .tag("accion", "aprobado")
                .register(registry);
        this.pickingDespachado = Counter.builder("negociar.pickings.despachados.total")
                .description("Total de órdenes de picking despachadas")
                .register(registry);
    }

    public void registrarLoginExito() {
        loginExito.increment();
    }

    public void registrarLoginFallo() {
        loginFallo.increment();
    }

    public void registrarLoginBloqueado() {
        loginBloqueado.increment();
    }

    public void registrarMovimiento(String tipo) {
        if ("ENTRADA".equalsIgnoreCase(tipo)) {
            movimientoEntrada.increment();
        } else if ("SALIDA".equalsIgnoreCase(tipo)) {
            movimientoSalida.increment();
        }
    }

    public void registrarAjusteSolicitado() {
        ajusteSolicitado.increment();
    }

    public void registrarAjusteAprobado() {
        ajusteAprobado.increment();
    }

    public void registrarPickingDespachado() {
        pickingDespachado.increment();
    }
}
