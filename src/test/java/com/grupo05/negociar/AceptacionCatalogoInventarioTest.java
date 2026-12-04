package com.grupo05.negociar;

import com.grupo05.negociar.common.config.FechaNegocio;
import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.model.entidades.catalogo.*;
import com.grupo05.negociar.model.entidades.inventario.*;
import com.grupo05.negociar.repository.catalogo.*;
import com.grupo05.negociar.repository.inventario.*;
import com.grupo05.negociar.repository.movimiento.MovimientoInventarioRepository;
import com.grupo05.negociar.repository.seguridad.UsuarioRepository;
import com.grupo05.negociar.service.catalogo.*;
import com.grupo05.negociar.service.inventario.*;
import com.grupo05.negociar.service.movimiento.MovimientoService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Datos propios por caso: nunca modifica los saldos de la demostración ni usa la base de la app. */
@SpringBootTest(properties = {
        "app.jwt.secret=test-secret-with-at-least-32-characters",
        "app.seed.admin-password=Test-Admin-2026!",
        "app.seed.operator-password=Test-Operador-2026!"
})
@AutoConfigureMockMvc
class AceptacionCatalogoInventarioTest {
    @Autowired CategoriaService categoriaService;
    @Autowired CategoriaRepository categorias;
    @Autowired ProductoService productoService;
    @Autowired ProductoRepository productos;
    @Autowired UbicacionService ubicacionService;
    @Autowired UbicacionRepository ubicaciones;
    @Autowired ProveedorRepository proveedores;
    @Autowired ProductoProveedorRepository asociaciones;
    @Autowired LoteRepository lotes;
    @Autowired ExistenciaRepository existencias;
    @Autowired ExistenciaService stock;
    @Autowired AlertaService alertas;
    @Autowired MovimientoService movimientos;
    @Autowired MovimientoInventarioRepository movimientosRepo;
    @Autowired UsuarioRepository usuarios;
    @Autowired MockMvc mvc;
    @Autowired PlatformTransactionManager transacciones;

    private record Datos(Producto producto, Ubicacion ubicacion, Proveedor proveedor,
                         ProductoProveedor asociacion) { }

    private String codigo() { return "ACEP-" + UUID.randomUUID().toString().substring(0, 18); }

    private Categoria categoria(String nombre) {
        var c = new Categoria();
        c.setNombre(nombre);
        return categoriaService.registrar(c);
    }

    private Producto producto(String codigo, String presentacion) {
        var p = new Producto();
        p.setCodigo(codigo); p.setNombre("Producto de aceptación " + codigo);
        p.setUnidadPresentacion(presentacion); p.setStockMinimo(2);
        p.setPesoUnitarioKg(java.math.BigDecimal.ONE);
        return p;
    }

    private Datos datos() {
        var categoria = categoria(codigo());
        var producto = productoService.registrar(producto(codigo(), "Caja de 10"), categoria.getIdCategoria());
        var ubicacion = new Ubicacion();
        ubicacion.setCodigo(codigo()); ubicacion.setNombre("Zona de aceptación");
        ubicacion.setTipo("ALMACEN"); ubicacion = ubicacionService.registrar(ubicacion);
        var proveedor = new Proveedor();
        proveedor.setRazonSocial("Proveedor de aceptación");
        proveedor.setRuc(String.format("%011d", ThreadLocalRandom.current().nextLong(10_000_000_000L, 100_000_000_000L)));
        proveedor = proveedores.saveAndFlush(proveedor);
        var asociacion = new ProductoProveedor();
        asociacion.setProducto(producto); asociacion.setProveedor(proveedor);
        asociacion = asociaciones.saveAndFlush(asociacion);
        return new Datos(producto, ubicacion, proveedor, asociacion);
    }

    private Existencia existencia(Datos d, String codigo, LocalDate vence, boolean activo,
                                  long fisico, long reservado) {
        var lote = new Lote();
        lote.setProducto(d.producto()); lote.setCodigoLote(codigo);
        lote.setFechaVencimiento(vence); lote.setEstado(activo); lote = lotes.saveAndFlush(lote);
        var e = new Existencia();
        e.setProducto(d.producto()); e.setLote(lote); e.setUbicacion(d.ubicacion());
        e.setStockFisico(fisico); e.setStockReservado(reservado);
        return existencias.saveAndFlush(e);
    }

    private Long actor(String correo) { return usuarios.findByCorreo(correo).orElseThrow().getIdUsuario(); }

    @Test
    void cp13HistorialInactivoProtegePresentacionSinGuardarOtrosCambios() {
        var d = datos();
        existencia(d, codigo(), FechaNegocio.hoy().plusYears(1), false, 0, 0);
        var cambio = producto(codigo(), "Litros");
        assertThrows(ReglaNegocioException.class, () -> productoService.modificar(
                d.producto().getIdProducto(), cambio, d.producto().getCategoria().getIdCategoria()));
        var actual = productos.findById(d.producto().getIdProducto()).orElseThrow();
        assertEquals("Caja de 10", actual.getUnidadPresentacion());
        assertEquals(d.producto().getCodigo(), actual.getCodigo());
        assertEquals(d.producto().getNombre(), actual.getNombre());
    }

    @Test
    void cp14CategoriaRechazaDuplicadosYConservaEstadosAlEditar() {
        var primera = categoria(codigo());
        var segunda = categoria(codigo());
        long antes = categorias.count();
        var duplicada = new Categoria(); duplicada.setNombre("  " + primera.getNombre() + "  ");
        assertThrows(ReglaNegocioException.class, () -> categoriaService.registrar(duplicada));
        assertThrows(ReglaNegocioException.class, () -> categoriaService.modificar(segunda.getIdCategoria(), duplicada));
        assertEquals(antes, categorias.count());
        assertEquals(segunda.getNombre(), categorias.findById(segunda.getIdCategoria()).orElseThrow().getNombre());
        categoriaService.desactivar(segunda.getIdCategoria());
        var cambio = new Categoria(); cambio.setNombre(codigo()); cambio.setDescripcion("Editada estando inactiva");
        categoriaService.modificar(segunda.getIdCategoria(), cambio);
        assertFalse(categorias.findById(segunda.getIdCategoria()).orElseThrow().getEstado());
        categoriaService.activar(segunda.getIdCategoria());
        assertTrue(categorias.findById(segunda.getIdCategoria()).orElseThrow().getEstado());
    }

    private void recepcionRechazadaSinEscrituras(Datos d) {
        String codigo = codigo();
        long antesMovimientos = movimientosRepo.count();
        long antesExistencias = existencias.count();
        long antesLotes = lotes.count();
        assertThrows(ReglaNegocioException.class, () -> movimientos.registrarEntrada(
                d.producto().getIdProducto(), d.proveedor().getIdProveedor(), codigo, null,
                FechaNegocio.hoy().plusYears(1), d.ubicacion().getIdUbicacion(), 3,
                codigo, null, actor("admin@negociar.com")));
        assertEquals(antesMovimientos, movimientosRepo.count());
        assertEquals(antesExistencias, existencias.count());
        assertEquals(antesLotes, lotes.count());
    }

    @Test
    void cp15ProveedorInactivoNoDejaLoteExistenciaNiMovimiento() {
        var d = datos();
        d.proveedor().setEstado(false); proveedores.saveAndFlush(d.proveedor());
        recepcionRechazadaSinEscrituras(d);
    }

    @Test
    void cp15AsociacionInactivaNoDejaLoteExistenciaNiMovimiento() {
        var d = datos();
        d.asociacion().setEstado(false); asociaciones.saveAndFlush(d.asociacion());
        recepcionRechazadaSinEscrituras(d);
    }

    @Test
    void cp15ProveedorSinAsociacionNoDejaLoteExistenciaNiMovimiento() {
        var d = datos(); asociaciones.deleteById(d.asociacion().getIdProductoProveedor());
        recepcionRechazadaSinEscrituras(d);
    }

    @Test
    void cp16UbicacionConSaldoReservadoNoSeDesactivaYVaciaSi() {
        var d = datos();
        ubicacionService.desactivar(d.ubicacion().getIdUbicacion());
        assertFalse(ubicaciones.findById(d.ubicacion().getIdUbicacion()).orElseThrow().getEstado());
        ubicacionService.activar(d.ubicacion().getIdUbicacion());
        existencia(d, codigo(), FechaNegocio.hoy().plusYears(1), true, 5, 3);
        assertThrows(ReglaNegocioException.class, () -> ubicacionService.desactivar(d.ubicacion().getIdUbicacion()));
        assertTrue(ubicaciones.findById(d.ubicacion().getIdUbicacion()).orElseThrow().getEstado());
    }

    @Test
    void cp17PaginacionWebLimitaCincuentaYRecorreProductoSinOmisiones() throws Exception {
        var d = datos();
        Set<Long> esperados = new HashSet<>();
        for (int i = 0; i < 53; i++) esperados.add(existencia(d, codigo(), null, true, 10, 3).getIdExistencia());
        var ajeno = datos(); existencia(ajeno, codigo(), null, true, 50, 0);
        var sesion = new MockHttpSession();
        sesion.setAttribute("usuarioLogueado", usuarios.findByCorreo("admin@negociar.com").orElseThrow());
        Set<Long> obtenidos = new HashSet<>();
        for (int pagina = 0; pagina < 2; pagina++) {
            var resultado = mvc.perform(get("/inventario/producto/{id}", d.producto().getIdProducto())
                            .session(sesion).param("size", "999").param("page", String.valueOf(pagina)))
                    .andExpect(status().isOk()).andReturn();
            @SuppressWarnings("unchecked")
            Page<Existencia> lista = (Page<Existencia>) resultado.getModelAndView().getModel().get("pagina");
            assertEquals(50, lista.getSize()); assertEquals(53, lista.getTotalElements());
            assertEquals(pagina == 0 ? 50 : 3, lista.getNumberOfElements());
            for (var e : lista) {
                assertEquals(d.producto().getIdProducto(), e.getProducto().getIdProducto());
                assertEquals(7, e.getStockDisponible());
                assertTrue(obtenidos.add(e.getIdExistencia()), "No repetir una existencia entre páginas");
            }
        }
        assertEquals(esperados, obtenidos);
        assertTrue(stock.listarPaginado(d.producto().getIdProducto(), PageRequest.of(2, 50)).isEmpty());
        assertTrue(stock.listarPaginado(Long.MAX_VALUE, PageRequest.of(0, 20)).isEmpty());
    }

    @Test
    void cp05MinimoUsaLibreElegibleYSeparaVencimientoHoyDeProximos() {
        var d = datos(); LocalDate hoy = FechaNegocio.hoy();
        existencia(d, codigo(), hoy.plusDays(30), true, 5, 3);
        var vencido = existencia(d, codigo(), hoy, true, 100, 0);
        var bloqueado = existencia(d, codigo(), hoy.plusDays(1), false, 100, 0);
        var alarma = alertas.obtenerAlertasBajoStock().stream()
                .filter(a -> a.getProducto().getIdProducto().equals(d.producto().getIdProducto())).findFirst().orElseThrow();
        assertEquals(2, alarma.getStockActual());
        Set<Long> proximos = alertas.obtenerLotesPorVencer(30).stream().map(Lote::getIdLote).collect(Collectors.toSet());
        assertFalse(proximos.contains(vencido.getLote().getIdLote()));
        assertFalse(proximos.contains(bloqueado.getLote().getIdLote()));
        assertTrue(alertas.obtenerLotesVencidos().stream().anyMatch(l -> l.getIdLote().equals(vencido.getLote().getIdLote())));
        existencia(d, codigo(), hoy.plusDays(31), true, 1, 0);
        assertTrue(alertas.obtenerAlertasBajoStock().stream()
                .noneMatch(a -> a.getProducto().getIdProducto().equals(d.producto().getIdProducto())));
    }

    private List<Boolean> simultaneas(Supplier<Boolean> primera, Supplier<Boolean> segunda) throws Exception {
        var listos = new CountDownLatch(2); var salida = new CountDownLatch(1);
        ExecutorService hilos = Executors.newFixedThreadPool(2);
        try {
            List<Future<Boolean>> resultados = new ArrayList<>();
            for (var operacion : List.of(primera, segunda)) resultados.add(hilos.submit(() -> {
                listos.countDown();
                if (!salida.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("No se liberó la barrera");
                return operacion.get();
            }));
            assertTrue(listos.await(10, TimeUnit.SECONDS)); salida.countDown();
            return List.of(resultados.get(0).get(20, TimeUnit.SECONDS), resultados.get(1).get(20, TimeUnit.SECONDS));
        } finally { salida.countDown(); hilos.shutdownNow(); }
    }

    @Test
    void cp02ReintentosSimultaneosRegistranUnaSolaEntrada() throws Exception {
        var d = datos(); String lote = codigo(); String referencia = codigo();
        Long admin = actor("admin@negociar.com");
        long antes = movimientosRepo.count();
        Supplier<Boolean> entrada = () -> movimientos.registrarEntrada(d.producto().getIdProducto(),
                d.proveedor().getIdProveedor(), lote, null, FechaNegocio.hoy().plusYears(1),
                d.ubicacion().getIdUbicacion(), 3, referencia, null, admin) != null;
        assertEquals(List.of(true, true), simultaneas(entrada, entrada));
        assertEquals(antes + 1, movimientosRepo.count());
        var saldos = existencias.findByProducto_IdProducto(d.producto().getIdProducto());
        assertEquals(1, saldos.size()); assertEquals(3, saldos.getFirst().getStockFisico());
    }

    @Test
    void cp03DosActoresNoRetiranCatorceUnidadesDeUnSaldoDiez() throws Exception {
        var d = datos(); var e = existencia(d, codigo(), FechaNegocio.hoy().plusYears(1), true, 10, 0);
        Long admin = actor("admin@negociar.com"), operador = actor("almacen@negociar.com");
        long antes = movimientosRepo.count();
        java.util.function.Function<Long, Boolean> retirar = actor -> {
            try {
                movimientos.registrarSalidaDirectaFEFO(d.producto().getIdProducto(), d.ubicacion().getIdUbicacion(),
                        7, codigo(), null, actor);
                return true;
            } catch (ReglaNegocioException rechazo) { return false; }
        };
        var resultados = simultaneas(() -> retirar.apply(admin), () -> retirar.apply(operador));
        assertEquals(1, resultados.stream().filter(Boolean::booleanValue).count());
        assertEquals(antes + 1, movimientosRepo.count());
        var saldo = existencias.findById(e.getIdExistencia()).orElseThrow();
        assertEquals(3, saldo.getStockFisico()); assertEquals(0, saldo.getStockReservado());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void cp09SaldoConcurrenteSeReleeAunqueLaTransaccionLoConsultoAntes(boolean reservar) throws Exception {
        var d = datos(); var e = existencia(d, codigo(), FechaNegocio.hoy().plusYears(1), true, 10, 0);
        var leidas = new CountDownLatch(2);
        Supplier<Boolean> operacion = () -> {
            try {
                return new TransactionTemplate(transacciones).execute(estado -> {
                    // Reproduce la lectura que hace picking antes de invocar el servicio de stock.
                    assertEquals(10, existencias.findById(e.getIdExistencia()).orElseThrow().getStockFisico());
                    leidas.countDown();
                    try {
                        if (!leidas.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Falta la segunda lectura");
                    } catch (InterruptedException interrupcion) {
                        Thread.currentThread().interrupt(); throw new IllegalStateException(interrupcion);
                    }
                    if (reservar) stock.modificarStockReservado(e.getIdExistencia(), 7);
                    else stock.modificarStockFisico(e.getIdExistencia(), -7);
                    return true;
                });
            } catch (ReglaNegocioException rechazo) { return false; }
        };
        var resultados = simultaneas(operacion, operacion);
        assertEquals(1, resultados.stream().filter(Boolean::booleanValue).count(),
                "Solo una operación puede comprometer siete unidades de un saldo diez");
        var saldo = existencias.findById(e.getIdExistencia()).orElseThrow();
        assertEquals(reservar ? 10 : 3, saldo.getStockFisico());
        assertEquals(reservar ? 7 : 0, saldo.getStockReservado());
    }
}
