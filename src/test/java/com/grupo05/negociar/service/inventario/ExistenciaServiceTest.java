package com.grupo05.negociar.service.inventario;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.model.entidades.inventario.Existencia;
import com.grupo05.negociar.repository.inventario.ExistenciaRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(properties = {
        "app.jwt.secret=test-secret-with-at-least-32-characters",
        "app.seed.admin-password=Test-Admin-2026!",
        "app.seed.operator-password=Test-Operador-2026!"
})
@AutoConfigureMockMvc
class ExistenciaServiceTest {

    @Autowired
    private ExistenciaRepository existenciaRepository;

    @Autowired
    private ExistenciaService existenciaService;

    private Long idExistencia;
    private Long stockFisicoAnterior;
    private Long stockReservadoAnterior;

    @BeforeEach
    void setReservedAndPhysicalStockToSameBalance() {
        Existencia existencia = existenciaRepository.findAll().getFirst();
        idExistencia = existencia.getIdExistencia();
        stockFisicoAnterior = existencia.getStockFisico();
        stockReservadoAnterior = existencia.getStockReservado();
        existencia.setStockFisico(100L);
        existencia.setStockReservado(100L);
        existenciaRepository.saveAndFlush(existencia);
    }

    @AfterEach
    void restoreOriginalBalances() {
        Existencia existencia = existenciaRepository.findById(idExistencia).orElseThrow();
        existencia.setStockFisico(stockFisicoAnterior);
        existencia.setStockReservado(stockReservadoAnterior);
        existenciaRepository.saveAndFlush(existencia);
    }

    @Test
    void consumesPhysicalAndReservedStockInOneOperation() {
        existenciaService.consumirStockReservado(idExistencia, 100L);

        Existencia actual = existenciaRepository.findById(idExistencia).orElseThrow();
        assertEquals(0L, actual.getStockFisico());
        assertEquals(0L, actual.getStockReservado());
        assertEquals(0L, actual.getStockDisponible());
    }

    @Test
    void rejectsConsumptionAboveReservedStockWithoutChangingEitherBalance() {
        assertThrows(ReglaNegocioException.class,
                () -> existenciaService.consumirStockReservado(idExistencia, 101L));

        Existencia actual = existenciaRepository.findById(idExistencia).orElseThrow();
        assertEquals(100L, actual.getStockFisico());
        assertEquals(100L, actual.getStockReservado());
        assertEquals(0L, actual.getStockDisponible());
    }
}
