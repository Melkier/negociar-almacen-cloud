package com.grupo05.negociar;

import com.grupo05.negociar.common.config.FechaNegocio;
import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import com.grupo05.negociar.repository.inventario.ExistenciaRepository;
import com.grupo05.negociar.repository.movimiento.MovimientoInventarioRepository;
import com.grupo05.negociar.repository.seguridad.RolRepository;
import com.grupo05.negociar.repository.seguridad.UsuarioRepository;
import com.grupo05.negociar.service.inventario.ExistenciaService;
import com.grupo05.negociar.service.inventario.LoteService;
import com.grupo05.negociar.service.movimiento.AjusteTecnicoService;
import com.grupo05.negociar.service.seguridad.UsuarioService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;

@SpringBootTest(properties = {
        "app.jwt.secret=test-secret-with-at-least-32-characters",
        "app.seed.admin-password=Test-Admin-2026!",
        "app.seed.operator-password=Test-Operador-2026!"
})
class ObservacionesDocenteTest {
    @Autowired AjusteTecnicoService ajustes;
    @Autowired ExistenciaRepository existencias;
    @Autowired ExistenciaService stock;
    @Autowired UsuarioRepository usuarios;
    @Autowired UsuarioService usuarioService;
    @Autowired RolRepository roles;
    @Autowired MovimientoInventarioRepository movimientos;
    @Autowired LoteService lotes;
    @Autowired com.grupo05.negociar.service.movimiento.MovimientoService movimientoService;
    @Autowired com.grupo05.negociar.repository.catalogo.ProveedorRepository proveedores;
    @Autowired com.grupo05.negociar.service.distribucion.SolicitudDistribucionService solicitudes;
    @Autowired com.grupo05.negociar.repository.distribucion.SolicitudDistribucionRepository solicitudesRepo;
    @Autowired com.grupo05.negociar.repository.auditoria.AuditoriaEventoRepository auditoria;
    @Autowired com.grupo05.negociar.service.distribucion.PickingService pickingService;

    @Test
    void altasSeguidasNoDuplicanCodigosDeSolicitudNiPicking() {
        Long producto = existencias.findAll().getFirst().getProducto().getIdProducto();
        var codigosSolicitud = new java.util.HashSet<String>();
        var codigosPicking = new java.util.HashSet<String>();
        for (int i = 0; i < 20; i++) {
            var solicitud = new com.grupo05.negociar.model.entidades.distribucion.SolicitudDistribucion();
            solicitud.setDestino("Prueba de altas consecutivas");
            solicitud = solicitudes.registrar(solicitud, java.util.List.of(
                    new com.grupo05.negociar.service.distribucion.dto.LineaItemSolicitudDTO(producto, 1L, null)));
            var picking = pickingService.crearPicking(solicitud.getIdSolicitud(), "almacen@negociar.com");
            assertTrue(codigosSolicitud.add(solicitud.getCodigoSolicitud()));
            assertTrue(codigosPicking.add(picking.getCodigoPicking()));
            assertTrue(solicitud.getCodigoSolicitud().length() <= 30);
            assertTrue(picking.getCodigoPicking().length() <= 30);
        }
    }

    @Test
    void bloqueoYLiberacionDeLoteConservanAuditoriaEnElMotorReal() {
        var lote = existencias.findAll().getFirst().getLote();
        Long admin = usuarios.findByCorreo("admin@negociar.com").orElseThrow().getIdUsuario();
        long antes = auditoria.count();
        lotes.cambiarEstado(lote.getIdLote(), false, "Prueba de bloqueo", admin);
        assertFalse(lotes.obtenerPorId(lote.getIdLote()).getEstado());
        assertEquals(antes + 1, auditoria.count());
        lotes.cambiarEstado(lote.getIdLote(), true, "Prueba de liberación", admin);
        assertTrue(lotes.obtenerPorId(lote.getIdLote()).getEstado());
        assertEquals(antes + 2, auditoria.count());
    }

    private Usuario segundoAdministrador() {
        Usuario usuario = new Usuario();
        usuario.setNombres("Segundo"); usuario.setApellidos("Administrador");
        usuario.setCorreo(UUID.randomUUID() + "@example.test");
        usuario.setPasswordHash("Prueba-Segunda-2026!");
        return usuarioService.registrar(usuario, roles.findByNombre("ADMIN").orElseThrow().getIdRol());
    }

    @Test
    void ajusteExigeOtraIdentidadYSeAplicaUnaSolaVez() {
        var existencia = existencias.findAll().getFirst();
        Long id = existencia.getIdExistencia();
        long base = existencia.getStockFisico();
        var admin = usuarios.findByCorreo("admin@negociar.com").orElseThrow();
        var segundo = segundoAdministrador();
        var solicitud = ajustes.solicitar(id, base + 1, "Conteo verificado", null, admin.getIdUsuario());
        assertEquals(base, existencias.findById(id).orElseThrow().getStockFisico());
        long cabeceras = movimientos.count();
        assertThrows(ReglaNegocioException.class, () -> ajustes.aprobar(solicitud.getId(), admin.getIdUsuario()));
        assertEquals(cabeceras, movimientos.count());
        ajustes.aprobar(solicitud.getId(), segundo.getIdUsuario());
        assertEquals(base + 1, existencias.findById(id).orElseThrow().getStockFisico());
        assertThrows(ReglaNegocioException.class, () -> ajustes.aprobar(solicitud.getId(), segundo.getIdUsuario()));
        assertEquals(cabeceras + 1, movimientos.count());
        stock.modificarStockFisico(id, -1);
    }

    @Test
    void ajusteRechazaSaldoModificadoSinCabeceraHuerfana() {
        var existencia = existencias.findAll().getFirst();
        var admin = usuarios.findByCorreo("admin@negociar.com").orElseThrow();
        var segundo = segundoAdministrador();
        var solicitud = ajustes.solicitar(existencia.getIdExistencia(), existencia.getStockFisico() + 2,
                "Conteo anterior", null, admin.getIdUsuario());
        stock.modificarStockFisico(existencia.getIdExistencia(), 1);
        long cabeceras = movimientos.count();
        try {
            assertThrows(ReglaNegocioException.class, () -> ajustes.aprobar(solicitud.getId(), segundo.getIdUsuario()));
            assertEquals(cabeceras, movimientos.count());
        } finally {
            stock.modificarStockFisico(existencia.getIdExistencia(), -1);
        }
    }

    @Test
    void recepcionRechazaVencimientoHoyYFechasAlteradas() {
        var existencia = existencias.findAll().getFirst();
        Long producto = existencia.getProducto().getIdProducto();
        assertThrows(ReglaNegocioException.class, () -> lotes.registrarOObtener(producto,
                "VENCE-HOY-" + UUID.randomUUID(), null, FechaNegocio.hoy(), null));
        var lote = existencia.getLote();
        assertThrows(ReglaNegocioException.class, () -> lotes.registrarOObtener(producto,
                lote.getCodigoLote(), lote.getFechaFabricacion(), FechaNegocio.hoy().plusYears(10), null));
    }

    @Test
    void reintentoEntradaRecuperaMovimientoSinDuplicarStockYRechazaOtrosDatos() {
        var existencia = existencias.findAll().getFirst();
        Long producto = existencia.getProducto().getIdProducto();
        Long ubicacion = existencia.getUbicacion().getIdUbicacion();
        Long proveedor = proveedores.findByEstadoTrue().getFirst().getIdProveedor();
        Long admin = usuarios.findByCorreo("admin@negociar.com").orElseThrow().getIdUsuario();
        String lote = ("RETRY-" + UUID.randomUUID()).toUpperCase();
        String referencia = "RETRY-" + UUID.randomUUID();
        var fecha = FechaNegocio.hoy().plusYears(1);
        var primero = movimientoService.registrarEntrada(producto, proveedor, lote, null, fecha,
                ubicacion, 3, referencia, null, admin);
        long cantidadMovimientos = movimientos.count();
        var repetido = movimientoService.registrarEntrada(producto, proveedor, lote, null, fecha,
                ubicacion, 3, referencia, null, admin);
        assertEquals(primero.getIdMovimiento(), repetido.getIdMovimiento());
        assertEquals(cantidadMovimientos, movimientos.count());
        assertThrows(ReglaNegocioException.class, () -> movimientoService.registrarEntrada(
                producto, proveedor, lote, null, fecha, ubicacion, 4, referencia, null, admin));
        assertEquals(3L, existencias.findByProducto_IdProducto(producto).stream()
                .filter(e -> lote.equals(e.getLote().getCodigoLote())).findFirst().orElseThrow().getStockFisico());
    }

    @Test
    void solicitudDuplicadaRevierteCabecera() {
        Long producto = existencias.findAll().getFirst().getProducto().getIdProducto();
        var solicitud = new com.grupo05.negociar.model.entidades.distribucion.SolicitudDistribucion();
        solicitud.setDestino("Destino QA rollback");
        long antes = solicitudesRepo.count();
        var linea = new com.grupo05.negociar.service.distribucion.dto.LineaItemSolicitudDTO(producto, 1L, null);
        assertThrows(ReglaNegocioException.class, () -> solicitudes.registrar(solicitud, java.util.List.of(linea, linea)));
        assertEquals(antes, solicitudesRepo.count());
    }
}
