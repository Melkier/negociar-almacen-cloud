package com.grupo05.negociar;

import com.grupo05.negociar.common.config.FechaNegocio;
import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.model.entidades.catalogo.*;
import com.grupo05.negociar.model.entidades.inventario.*;
import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import com.grupo05.negociar.repository.catalogo.*;
import com.grupo05.negociar.repository.inventario.*;
import com.grupo05.negociar.repository.movimiento.MovimientoInventarioRepository;
import com.grupo05.negociar.repository.seguridad.*;
import com.grupo05.negociar.service.catalogo.UbicacionService;
import com.grupo05.negociar.service.inventario.ExistenciaService;
import com.grupo05.negociar.service.movimiento.*;
import com.grupo05.negociar.service.seguridad.UsuarioService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doAnswer;

@SpringBootTest(properties = {
        "app.jwt.secret=test-secret-with-at-least-32-characters",
        "app.seed.admin-password=Test-Admin-2026!",
        "app.seed.operator-password=Test-Operador-2026!"
})
class UbicacionConcurrenciaTest {
    @Autowired CategoriaRepository categorias;
    @Autowired ProductoRepository productos;
    @Autowired UbicacionRepository ubicaciones;
    @Autowired ProveedorRepository proveedores;
    @Autowired ProductoProveedorRepository asociaciones;
    @Autowired LoteRepository lotes;
    @Autowired ExistenciaRepository existencias;
    @Autowired UsuarioRepository usuarios;
    @Autowired RolRepository roles;
    @Autowired UsuarioService usuarioService;
    @Autowired MovimientoService movimientos;
    @Autowired MovimientoInventarioRepository movimientosRepo;
    @Autowired AjusteTecnicoService ajustes;
    @Autowired PlatformTransactionManager transacciones;
    @MockitoSpyBean ExistenciaService stock;
    @MockitoSpyBean UbicacionService ubicacionService;

    private record Datos(Producto producto, Ubicacion ubicacion, Proveedor proveedor,
                         Lote lote, Existencia existencia) { }

    private Datos datos(long fisico) {
        String unico = UUID.randomUUID().toString();
        var categoria = new Categoria(); categoria.setNombre("RF04-" + unico);
        categoria = categorias.saveAndFlush(categoria);
        var producto = new Producto(); producto.setCodigo("RF04-" + unico);
        producto.setNombre("Producto RF04"); producto.setCategoria(categoria);
        producto.setUnidadPresentacion("Caja"); producto.setPesoUnitarioKg(BigDecimal.ONE);
        producto = productos.saveAndFlush(producto);
        var ubicacion = new Ubicacion(); ubicacion.setCodigo(unico.substring(0, 25));
        ubicacion.setNombre("Ubicación RF04"); ubicacion = ubicaciones.saveAndFlush(ubicacion);
        var proveedor = new Proveedor(); proveedor.setRazonSocial("Proveedor RF04");
        proveedor.setRuc(String.format("%011d", ThreadLocalRandom.current().nextLong(10_000_000_000L, 100_000_000_000L)));
        proveedor = proveedores.saveAndFlush(proveedor);
        var asociacion = new ProductoProveedor(); asociacion.setProducto(producto); asociacion.setProveedor(proveedor);
        asociaciones.saveAndFlush(asociacion);
        var lote = new Lote(); lote.setProducto(producto); lote.setCodigoLote(("RF04-" + unico).toUpperCase());
        lote.setFechaVencimiento(FechaNegocio.hoy().plusYears(1)); lote = lotes.saveAndFlush(lote);
        var existencia = new Existencia(); existencia.setProducto(producto); existencia.setUbicacion(ubicacion);
        existencia.setLote(lote); existencia.setStockFisico(fisico); existencia.setStockReservado(0L);
        existencia = existencias.saveAndFlush(existencia);
        return new Datos(producto, ubicacion, proveedor, lote, existencia);
    }

    private boolean recibir(Datos d) {
        try {
            movimientos.registrarEntrada(d.producto().getIdProducto(), d.proveedor().getIdProveedor(),
                    d.lote().getCodigoLote(), null, d.lote().getFechaVencimiento(),
                    d.ubicacion().getIdUbicacion(), 3, "RF04-" + UUID.randomUUID(), null,
                    usuarios.findByCorreo("admin@negociar.com").orElseThrow().getIdUsuario());
            return true;
        } catch (ReglaNegocioException rechazo) { return false; }
    }

    private static void esperar(CountDownLatch señal) {
        try { assertTrue(señal.await(10, TimeUnit.SECONDS), "No se alcanzó el punto de sincronización"); }
        catch (InterruptedException interrupcion) {
            Thread.currentThread().interrupt(); throw new IllegalStateException(interrupcion);
        }
    }

    @Test
    void recepcionRechazaUbicacionDesactivadaDespuesDeLaLecturaInicial() throws Exception {
        var d = datos(0); long movimientosAntes = movimientosRepo.count();
        var leida = new CountDownLatch(1); var desactivada = new CountDownLatch(1);
        ExecutorService hilos = Executors.newSingleThreadExecutor();
        try {
            var entrada = hilos.submit(() -> new TransactionTemplate(transacciones).execute(estado -> {
                assertTrue(ubicaciones.findById(d.ubicacion().getIdUbicacion()).orElseThrow().getEstado());
                leida.countDown(); esperar(desactivada);
                boolean recibida = recibir(d);
                if (!recibida) estado.setRollbackOnly();
                return recibida;
            }));
            esperar(leida);
            ubicacionService.desactivar(d.ubicacion().getIdUbicacion()); desactivada.countDown();
            assertFalse(entrada.get(15, TimeUnit.SECONDS), "No debe ingresar stock usando el estado anterior de la ubicación");
            assertEquals(0, existencias.findById(d.existencia().getIdExistencia()).orElseThrow().getStockFisico());
            assertEquals(movimientosAntes, movimientosRepo.count());
            assertFalse(ubicaciones.findById(d.ubicacion().getIdUbicacion()).orElseThrow().getEstado());
        } finally { desactivada.countDown(); cerrar(hilos); }
    }

    @Test
    void desactivacionEsperaRecepcionEnCursoYRechazaElSaldoConfirmado() throws Exception {
        var d = datos(0);
        var antesDeSumar = new CountDownLatch(1); var permitirSuma = new CountDownLatch(1);
        var desactivacionIniciada = new CountDownLatch(1);
        doAnswer(llamada -> {
            antesDeSumar.countDown(); esperar(permitirSuma);
            return llamada.callRealMethod();
        }).when(stock).modificarStockFisico(d.existencia().getIdExistencia(), 3);
        doAnswer(llamada -> {
            desactivacionIniciada.countDown(); return llamada.callRealMethod();
        }).when(ubicacionService).desactivar(d.ubicacion().getIdUbicacion());
        ExecutorService hilos = Executors.newFixedThreadPool(2);
        try {
            var entrada = hilos.submit(() -> recibir(d)); esperar(antesDeSumar);
            var baja = hilos.submit(() -> {
                try { ubicacionService.desactivar(d.ubicacion().getIdUbicacion()); return true; }
                catch (ReglaNegocioException rechazo) { return false; }
            });
            esperar(desactivacionIniciada);
            assertThrows(TimeoutException.class, () -> baja.get(250, TimeUnit.MILLISECONDS),
                    "La desactivación debe esperar al movimiento que ya está abierto");
            permitirSuma.countDown();
            assertTrue(entrada.get(15, TimeUnit.SECONDS));
            assertFalse(baja.get(15, TimeUnit.SECONDS));
            assertTrue(ubicaciones.findById(d.ubicacion().getIdUbicacion()).orElseThrow().getEstado());
            assertEquals(3, existencias.findById(d.existencia().getIdExistencia()).orElseThrow().getStockFisico());
        } finally { permitirSuma.countDown(); cerrar(hilos); }
    }

    private static void cerrar(ExecutorService hilos) {
        hilos.shutdown();
        try { if (!hilos.awaitTermination(15, TimeUnit.SECONDS)) hilos.shutdownNow(); }
        catch (InterruptedException interrupcion) { hilos.shutdownNow(); Thread.currentThread().interrupt(); }
    }

    @Test
    void reservaNoComprometeStockDeUbicacionInactivaHistorica() {
        var d = datos(3); d.ubicacion().setEstado(false); ubicaciones.saveAndFlush(d.ubicacion());
        assertThrows(ReglaNegocioException.class, () -> stock.modificarStockReservado(d.existencia().getIdExistencia(), 1));
        assertEquals(0, existencias.findById(d.existencia().getIdExistencia()).orElseThrow().getStockReservado());
    }

    @Test
    void ajustePositivoNoReabreSaldoEnUbicacionDesactivadaNiDejaCabecera() {
        var d = datos(0);
        var admin = usuarios.findByCorreo("admin@negociar.com").orElseThrow();
        var segundo = new Usuario(); segundo.setNombres("Segundo"); segundo.setApellidos("Aprobador RF04");
        segundo.setCorreo(UUID.randomUUID() + "@example.test"); segundo.setPasswordHash("Prueba-RF04-2026!");
        segundo = usuarioService.registrar(segundo, roles.findByNombre("ADMIN").orElseThrow().getIdRol());
        var solicitud = ajustes.solicitar(d.existencia().getIdExistencia(), 3, "Conteo RF04", null, admin.getIdUsuario());
        ubicacionService.desactivar(d.ubicacion().getIdUbicacion());
        long antes = movimientosRepo.count(); Long aprobador = segundo.getIdUsuario();
        assertThrows(ReglaNegocioException.class, () -> ajustes.aprobar(solicitud.getId(), aprobador));
        assertEquals(antes, movimientosRepo.count());
        assertEquals(0, existencias.findById(d.existencia().getIdExistencia()).orElseThrow().getStockFisico());
    }
}
