package com.grupo05.negociar.model.enums;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class OperacionDetalleConverterTest {

    private final OperacionDetalleConverter converter = new OperacionDetalleConverter();

    @Test
    void mapsLegacyOperationNamesToCanonicalValues() {
        assertEquals(OperacionDetalle.SUMA, converter.convertToEntityAttribute("ENTRADA"));
        assertEquals(OperacionDetalle.RESTA, converter.convertToEntityAttribute("SALIDA"));
    }

    @Test
    void mapsOperationsToDatabaseConstraintValuesAndReadsLegacyNames() {
        assertEquals("ENTRADA", converter.convertToDatabaseColumn(OperacionDetalle.SUMA));
        assertEquals("SALIDA", converter.convertToDatabaseColumn(OperacionDetalle.RESTA));
        assertEquals(OperacionDetalle.SUMA, converter.convertToEntityAttribute("ENTRADA"));
        assertEquals(OperacionDetalle.RESTA, converter.convertToEntityAttribute("SALIDA"));
        assertEquals(OperacionDetalle.SUMA, converter.convertToEntityAttribute("SUMA"));
        assertEquals(OperacionDetalle.RESTA, converter.convertToEntityAttribute("RESTA"));
        assertNull(converter.convertToDatabaseColumn(null));
        assertNull(converter.convertToEntityAttribute(null));
    }
}
