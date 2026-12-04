package com.grupo05.negociar.model.enums;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class OperacionDetalleConverter implements AttributeConverter<OperacionDetalle, String> {

    @Override
    public String convertToDatabaseColumn(OperacionDetalle operacion) {
        if (operacion == null) {
            return null;
        }
        return switch (operacion) {
            case SUMA -> "ENTRADA";
            case RESTA -> "SALIDA";
        };
    }

    @Override
    public OperacionDetalle convertToEntityAttribute(String valor) {
        if (valor == null) {
            return null;
        }
        return switch (valor) {
            case "ENTRADA" -> OperacionDetalle.SUMA;
            case "SALIDA" -> OperacionDetalle.RESTA;
            default -> OperacionDetalle.valueOf(valor);
        };
    }
}
