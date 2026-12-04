package com.grupo05.negociar.common.config;

import java.time.LocalDate;
import java.time.ZoneId;

/** Fecha operativa única del almacén, independiente de la zona del servidor. */
public final class FechaNegocio {
    private FechaNegocio() { }

    public static LocalDate hoy() {
        return LocalDate.now(ZoneId.of("America/Lima"));
    }

    public static boolean vencido(LocalDate vencimiento) {
        return vencimiento != null && !vencimiento.isAfter(hoy());
    }
}
