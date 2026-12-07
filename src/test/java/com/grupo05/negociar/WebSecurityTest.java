package com.grupo05.negociar;

import com.grupo05.negociar.repository.seguridad.UsuarioRepository;
import com.grupo05.negociar.repository.catalogo.ProductoRepository;
import com.grupo05.negociar.repository.distribucion.PickingRepository;
import com.grupo05.negociar.model.entidades.distribucion.Picking;
import com.grupo05.negociar.model.entidades.distribucion.DetalleSolicitud;
import com.grupo05.negociar.model.entidades.distribucion.SolicitudDistribucion;
import com.grupo05.negociar.model.entidades.catalogo.Camion;
import com.grupo05.negociar.model.entidades.catalogo.Producto;
import com.grupo05.negociar.repository.catalogo.ProveedorRepository;
import com.grupo05.negociar.repository.catalogo.UbicacionRepository;
import com.grupo05.negociar.model.entidades.inventario.Existencia;
import com.grupo05.negociar.model.entidades.inventario.Lote;
import com.grupo05.negociar.model.entidades.movimiento.DetalleMovimiento;
import com.grupo05.negociar.model.entidades.movimiento.MovimientoInventario;
import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import com.grupo05.negociar.model.enums.EstadoMovimiento;
import com.grupo05.negociar.model.enums.EstadoPicking;
import com.grupo05.negociar.model.enums.OperacionDetalle;
import com.grupo05.negociar.model.enums.TipoMovimiento;
import com.grupo05.negociar.repository.distribucion.DetalleSolicitudRepository;
import com.grupo05.negociar.service.distribucion.PickingService;
import com.grupo05.negociar.service.catalogo.CamionService;
import com.grupo05.negociar.service.distribucion.SolicitudDistribucionService;
import com.grupo05.negociar.service.distribucion.dto.LineaItemSolicitudDTO;
import com.grupo05.negociar.service.seguridad.JwtService;
import com.grupo05.negociar.service.seguridad.UsuarioService;
import com.grupo05.negociar.repository.inventario.ExistenciaRepository;
import com.grupo05.negociar.repository.inventario.LoteRepository;
import com.grupo05.negociar.repository.movimiento.DetalleMovimientoRepository;
import com.grupo05.negociar.repository.movimiento.MovimientoInventarioRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.LocalDateTime;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.math.BigDecimal;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "app.jwt.secret=test-secret-with-at-least-32-characters",
        "app.seed.admin-password=Test-Admin-2026!",
        "app.seed.operator-password=Test-Operador-2026!"
})
@AutoConfigureMockMvc
class WebSecurityTest {

    @Test
    void successfulWebLoginAndLotListRenderWithOpenSessionInViewDisabled() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String csrf = obtenerTokenCsrfEnContenido(mockMvc.perform(get("/login").session(session))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        var result = mockMvc.perform(post("/login").session(session)
                        .param("_csrf", csrf).param("correo", "admin@negociar.com")
                        .param("password", "Test-Admin-2026!"))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/inicio")).andReturn();
        MockHttpSession autenticada = (MockHttpSession) result.getRequest().getSession(false);
        mockMvc.perform(get("/inicio").session(autenticada)).andExpect(status().isOk());
        mockMvc.perform(get("/lotes").session(autenticada)).andExpect(status().isOk());
        var usuario = usuarioRepository.findByCorreo("admin@negociar.com").orElseThrow();
        var evento = new com.grupo05.negociar.model.entidades.auditoria.AuditoriaEvento();
        evento.setUsuario(usuario);
        evento.setEntidad("Prueba");
        evento.setAccion("ACTUALIZAR");
        auditoriaEventoRepository.saveAndFlush(evento);
        mockMvc.perform(get("/auditoria").session(autenticada)).andExpect(status().isOk());
    }

    @Autowired
    private com.grupo05.negociar.repository.auditoria.AuditoriaEventoRepository auditoriaEventoRepository;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private ProductoRepository productoRepository;

    @Autowired
    private ProveedorRepository proveedorRepository;

    @Autowired
    private UbicacionRepository ubicacionRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UsuarioService usuarioService;

    @Autowired
    private SolicitudDistribucionService solicitudService;

    @Autowired
    private PickingService pickingService;

    @Autowired
    private CamionService camionService;

    @Autowired
    private PickingRepository pickingRepository;

    @Autowired
    private DetalleSolicitudRepository detalleSolicitudRepository;

    @Autowired
    private ExistenciaRepository existenciaRepository;

    @Autowired
    private LoteRepository loteRepository;

    @Autowired
    private MovimientoInventarioRepository movimientoRepository;

    @Autowired
    private DetalleMovimientoRepository detalleMovimientoRepository;

    @Test
    void rendersCsrfTokenInWebLoginForm() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"_csrf\"")));
    }

    @Test
    void rejectsWebLoginPostWithoutCsrfToken() throws Exception {
        mockMvc.perform(post("/login")
                        .param("correo", "no-existe@negociar.com")
                        .param("password", "incorrecta"))
                .andExpect(status().isForbidden());
    }

    @Test
    void requiresJwtForProtectedApiRoutes() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/json"));
    }

    @Test
    void acceptsValidJwtForProtectedApiRoutes() throws Exception {
        String token = jwtService.crearToken(usuarioRepository.findByCorreo("admin@negociar.com").orElseThrow());
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void apiLoginIsNotBlockedByBrowserCsrfProtection() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"correo\":\"no-existe@negociar.com\",\"password\":\"incorrecta\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void inventoryApiReturnsStockForAuthenticatedOperationalUser() throws Exception {
        String token = jwtService.crearToken(usuarioRepository.findByCorreo("admin@negociar.com").orElseThrow());
        mockMvc.perform(get("/api/inventario/existencias").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    @Test
    void productListShowsStockAndPreselectsProductForStockEntry() throws Exception {
        Usuario admin = usuarioRepository.findByCorreo("admin@negociar.com").orElseThrow();
        Producto producto = productoRepository.findByEstadoTrue().getFirst();
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("usuarioLogueado", admin);

        mockMvc.perform(get("/productos").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Stock físico")))
                .andExpect(content().string(containsString("Disponible")))
                .andExpect(content().string(containsString("/movimientos/entrada?idProducto=" + producto.getIdProducto())));

        mockMvc.perform(get("/movimientos/entrada")
                        .session(session)
                        .param("idProducto", producto.getIdProducto().toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("value=\"" + producto.getIdProducto() + "\"")))
                .andExpect(content().string(containsString("selected=\"selected\"")));
    }

    @Test
    void stockEntryAndFefoExitPersistInventoryAndDatabaseOperations() throws Exception {
        Usuario admin = usuarioRepository.findByCorreo("admin@negociar.com").orElseThrow();
        Producto producto = productoRepository.findByEstadoTrue().getFirst();
        var proveedor = proveedorRepository.findByEstadoTrue().getFirst();
        var ubicacion = ubicacionRepository.findByEstadoTrue().getFirst();
        long stockInicialEnUbicacion = existenciaRepository.findByProducto_IdProducto(producto.getIdProducto())
                .stream()
                .filter(existencia -> existencia.getUbicacion().getIdUbicacion().equals(ubicacion.getIdUbicacion()))
                .mapToLong(Existencia::getStockFisico)
                .sum();
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("usuarioLogueado", admin);
        String csrf = obtenerTokenCsrf(session);
        String codigoLote = "IT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String documentoEntrada = "IT-ENT-" + UUID.randomUUID();

        mockMvc.perform(post("/movimientos/entrada")
                        .session(session)
                        .param("_csrf", csrf)
                        .param("idProducto", producto.getIdProducto().toString())
                        .param("idProveedor", proveedor.getIdProveedor().toString())
                        .param("codigoLote", codigoLote)
                        .param("fechaFab", LocalDate.now().minusDays(1).toString())
                        .param("fechaVto", LocalDate.now().plusMonths(6).toString())
                        .param("idUbicacion", ubicacion.getIdUbicacion().toString())
                        .param("cantidad", "10")
                        .param("documentoReferencia", documentoEntrada))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("exito", containsString("Entrada")));

        MovimientoInventario entrada = movimientoRepository.findByTipoMovimiento(TipoMovimiento.ENTRADA)
                .stream()
                .filter(movimiento -> documentoEntrada.equals(movimiento.getDocumentoReferencia()))
                .findFirst()
                .orElseThrow();
        DetalleMovimiento detalleEntrada = detalleMovimientoRepository
                .findByMovimiento_IdMovimiento(entrada.getIdMovimiento()).getFirst();
        assertEquals(OperacionDetalle.SUMA, detalleEntrada.getOperacion());
        assertEquals("ENTRADA", jdbcTemplate.queryForObject(
                "SELECT operacion FROM inventario.detalle_movimiento WHERE id_detalle_movimiento = ?",
                String.class, detalleEntrada.getIdDetalleMovimiento()));

        mockMvc.perform(post("/movimientos/salida")
                        .session(session)
                        .param("_csrf", csrf)
                        .param("idProducto", producto.getIdProducto().toString())
                        .param("idUbicacion", ubicacion.getIdUbicacion().toString())
                        .param("cantidadTotal", "4")
                        .param("documentoReferencia", "IT-SAL-" + UUID.randomUUID()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("exito", containsString("Salida")));

        MovimientoInventario salida = movimientoRepository.findByTipoMovimiento(TipoMovimiento.SALIDA)
                .stream()
                .filter(movimiento -> movimiento.getDocumentoReferencia() != null
                        && movimiento.getDocumentoReferencia().startsWith("IT-SAL-"))
                .findFirst()
                .orElseThrow();
        DetalleMovimiento detalleSalida = detalleMovimientoRepository
                .findByMovimiento_IdMovimiento(salida.getIdMovimiento()).getFirst();
        assertEquals(OperacionDetalle.RESTA, detalleSalida.getOperacion());
        assertEquals("SALIDA", jdbcTemplate.queryForObject(
                "SELECT operacion FROM inventario.detalle_movimiento WHERE id_detalle_movimiento = ?",
                String.class, detalleSalida.getIdDetalleMovimiento()));
        long stockFinalEnUbicacion = existenciaRepository.findByProducto_IdProducto(producto.getIdProducto())
                .stream()
                .filter(existencia -> existencia.getUbicacion().getIdUbicacion().equals(ubicacion.getIdUbicacion()))
                .mapToLong(Existencia::getStockFisico)
                .sum();
        assertEquals(stockInicialEnUbicacion + 6, stockFinalEnUbicacion);
    }

    @Test
    void distributionApiCreatesValidatedRequestForAuthenticatedOperationalUser() throws Exception {
        String token = jwtService.crearToken(usuarioRepository.findByCorreo("admin@negociar.com").orElseThrow());
        Long idProducto = productoRepository.findAll().getFirst().getIdProducto();

        mockMvc.perform(post("/api/distribucion/solicitudes")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"destino":"Destino API","lineas":[{"idProducto":%d,"cantidad":2}]}
                                """.formatted(idProducto)))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    @Test
    void distributionApiRejectsNonPositiveRequestedQuantity() throws Exception {
        String token = jwtService.crearToken(usuarioRepository.findByCorreo("admin@negociar.com").orElseThrow());
        Long idProducto = productoRepository.findAll().getFirst().getIdProducto();

        mockMvc.perform(post("/api/distribucion/solicitudes")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"destino":"Destino API","lineas":[{"idProducto":%d,"cantidad":0}]}
                                """.formatted(idProducto)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void inventoryApiDeniesBasicUserRole() throws Exception {
        Usuario usuario = new Usuario();
        usuario.setNombres("Usuario");
        usuario.setApellidos("API");
        usuario.setCorreo("usuario-api@negociar.com");
        usuario.setPasswordHash("Clave-Prueba-2026!");
        Usuario registrado = usuarioService.registrarCuenta(usuario);
        String token = jwtService.crearToken(registrado);

        mockMvc.perform(get("/api/inventario/existencias").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void basicWebUserCanOnlyOpenDashboard() throws Exception {
        Usuario usuario = new Usuario();
        usuario.setNombres("Usuario");
        usuario.setApellidos("Dashboard");
        usuario.setCorreo("dashboard-user@negociar.com");
        usuario.setPasswordHash("Clave-Prueba-2026!");
        Usuario registrado = usuarioService.registrarCuenta(usuario);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("usuarioLogueado", registrado);

        mockMvc.perform(get("/inicio").session(session))
                .andExpect(status().isOk());
        mockMvc.perform(get("/pickings").session(session))
                .andExpect(status().isForbidden());
    }

    @Test
    void warehouseUserCanOpenOnlyAssignedPickingArea() throws Exception {
        Usuario operador = usuarioRepository.findByCorreo("almacen@negociar.com").orElseThrow();
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("usuarioLogueado", operador);

        mockMvc.perform(get("/pickings").session(session))
                .andExpect(status().isOk());
        mockMvc.perform(get("/login").session(session))
                .andExpect(status().isOk());
        mockMvc.perform(get("/solicitudes").session(session))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/logout")
                        .session(session)
                        .param("_csrf", obtenerTokenCsrf(session)))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    void warehouseCanSeeOnlyAssignedPickingsAndAdminCanReassignOpenOrders() throws Exception {
        Usuario operador = usuarioRepository.findByCorreo("almacen@negociar.com").orElseThrow();
        Long idProducto = productoRepository.findAll().getFirst().getIdProducto();

        SolicitudDistribucion solicitudAsignada = solicitudService.registrar(
                solicitud("Solicitud asignada"), List.of(new LineaItemSolicitudDTO(idProducto, 1L, null)));
        SolicitudDistribucion solicitudNoAsignada = solicitudService.registrar(
                solicitud("Solicitud no asignada"), List.of(new LineaItemSolicitudDTO(idProducto, 1L, null)));
        Picking pickingAsignable = pickingService.crearPicking(
                solicitudAsignada.getIdSolicitud(), "otro-operador@negociar.com");
        Picking pickingNoAsignado = pickingService.crearPicking(
                solicitudNoAsignada.getIdSolicitud(), "otro@negociar.com");

        MockHttpSession sesionOperador = new MockHttpSession();
        sesionOperador.setAttribute("usuarioLogueado", operador);
        mockMvc.perform(get("/pickings").session(sesionOperador))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString(pickingAsignable.getCodigoPicking()))))
                .andExpect(content().string(not(containsString(pickingNoAsignado.getCodigoPicking()))));
        mockMvc.perform(get("/pickings/{id}", pickingNoAsignado.getIdPicking()).session(sesionOperador))
                .andExpect(status().isForbidden());

        Usuario admin = usuarioRepository.findByCorreo("admin@negociar.com").orElseThrow();
        MockHttpSession sesionAdmin = new MockHttpSession();
        sesionAdmin.setAttribute("usuarioLogueado", admin);
        mockMvc.perform(get("/camiones").session(sesionAdmin))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Registrar camión")));
        String tokenCsrfAdmin = obtenerTokenCsrf(sesionAdmin);
        mockMvc.perform(post("/pickings/{id}/asignar", pickingAsignable.getIdPicking())
                        .session(sesionAdmin)
                        .param("_csrf", tokenCsrfAdmin)
                        .param("correoOperador", operador.getCorreo()))
                .andExpect(status().is3xxRedirection());

        assertEquals(operador.getCorreo(),
                pickingRepository.findById(pickingAsignable.getIdPicking()).orElseThrow().getResponsable());
        mockMvc.perform(get("/pickings").session(sesionOperador))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(pickingAsignable.getCodigoPicking())))
                .andExpect(content().string(not(containsString(pickingNoAsignado.getCodigoPicking()))));
        mockMvc.perform(get("/pickings/{id}", pickingAsignable.getIdPicking()).session(sesionOperador))
                .andExpect(status().isOk());
    }

    @Test
    void warehouseCompletesPickingAndDispatchesWithTruckAssignedByAdmin() throws Exception {
        Usuario operador = usuarioRepository.findByCorreo("almacen@negociar.com").orElseThrow();
        Existencia existencia = existenciaRepository.findAll().stream()
                .filter(item -> item.getStockFisico() - item.getStockReservado() >= 2)
                .filter(item -> {
                    Lote lote = loteRepository.findById(item.getLote().getIdLote()).orElseThrow();
                    return lote.getFechaVencimiento() == null
                            || !lote.getFechaVencimiento().isBefore(LocalDate.now());
                })
                .findFirst()
                .orElseThrow();
        Long idProducto = existencia.getProducto().getIdProducto();
        Long idExistencia = existencia.getIdExistencia();
        Producto producto = productoRepository.findById(idProducto).orElseThrow();
        if (producto.getPesoUnitarioKg() == null
                || producto.getPesoUnitarioKg().compareTo(BigDecimal.ZERO) <= 0) {
            producto.setPesoUnitarioKg(BigDecimal.ONE);
            producto = productoRepository.save(producto);
        }
        BigDecimal pesoEsperado = producto.getPesoUnitarioKg()
                .multiply(new BigDecimal("2"))
                .setScale(3, java.math.RoundingMode.HALF_UP);
        String sufijo = UUID.randomUUID().toString().substring(0, 8);
        Camion camion = new Camion();
        camion.setCodigo("TEST-" + sufijo);
        camion.setPlaca("TST-" + sufijo);
        camion.setCapacidadCargaKg(pesoEsperado.max(new BigDecimal("1000.000")));
        camion = camionService.registrar(camion);
        Camion camionPequeno = new Camion();
        camionPequeno.setCodigo("SMALL-" + sufijo);
        camionPequeno.setPlaca("SML-" + sufijo);
        camionPequeno.setCapacidadCargaKg(pesoEsperado.divide(new BigDecimal("2")));
        camionPequeno = camionService.registrar(camionPequeno);

        SolicitudDistribucion solicitud = solicitudService.registrar(
                solicitud("Flujo picking despacho"),
                List.of(new LineaItemSolicitudDTO(idProducto, 2L, null)));
        DetalleSolicitud linea = detalleSolicitudRepository
                .findBySolicitud_IdSolicitud(solicitud.getIdSolicitud()).getFirst();
        Picking picking = pickingService.crearPicking(solicitud.getIdSolicitud(), operador.getCorreo());
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("usuarioLogueado", operador);
        String detalleHtml = mockMvc.perform(get("/pickings/{id}", picking.getIdPicking()).session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Aceptar Picking")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String csrf = obtenerTokenCsrfEnContenido(detalleHtml);

        mockMvc.perform(post("/pickings/{id}/despachar", picking.getIdPicking())
                        .session(session)
                        .param("_csrf", csrf)
                        .param("direccionDespacho", "Destino de prueba")
                        .param("idCamionConfirmado", camion.getIdCamion().toString()))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(post("/pickings/{id}/recoger", picking.getIdPicking())
                        .session(session)
                        .param("_csrf", csrf)
                        .param("idDetalleSolicitud", linea.getIdDetalleSolicitud().toString())
                        .param("idExistencia", idExistencia.toString())
                        .param("cantidadRecogida", "1"))
                .andExpect(status().is3xxRedirection());
        assertEquals(EstadoPicking.PENDIENTE,
                pickingRepository.findById(picking.getIdPicking()).orElseThrow().getEstado());

        mockMvc.perform(post("/pickings/{id}/aceptar", picking.getIdPicking())
                        .session(session)
                        .param("_csrf", csrf))
                .andExpect(status().is3xxRedirection());
        assertEquals(EstadoPicking.ACEPTADO,
                pickingRepository.findById(picking.getIdPicking()).orElseThrow().getEstado());

        mockMvc.perform(post("/pickings/{id}/recoger", picking.getIdPicking())
                        .session(session)
                        .param("_csrf", csrf)
                        .param("idDetalleSolicitud", linea.getIdDetalleSolicitud().toString())
                        .param("idExistencia", idExistencia.toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("error", containsString("cantidad")));

        mockMvc.perform(post("/pickings/{id}/recoger", picking.getIdPicking())
                        .session(session)
                        .param("_csrf", csrf)
                        .param("idDetalleSolicitud", linea.getIdDetalleSolicitud().toString())
                        .param("idExistencia", idExistencia.toString())
                        .param("cantidadRecogida", "1"))
                .andExpect(status().is3xxRedirection());

        detalleHtml = mockMvc.perform(get("/pickings/{id}", picking.getIdPicking()).session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Registrar productos recogidos")))
                .andExpect(content().string(containsString("data-producto=\"" + idProducto + "\"")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String fragmentoFormularioRecogida = obtenerFormulario(
                detalleHtml, "/pickings/" + picking.getIdPicking() + "/recoger");
        csrf = obtenerTokenCsrfEnContenido(fragmentoFormularioRecogida);

        mockMvc.perform(get("/pickings/{id}", picking.getIdPicking()).session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Lotes Recogidos y Reservados en Picking")));

        mockMvc.perform(post("/pickings/{id}/completar", picking.getIdPicking())
                        .session(session)
                        .param("_csrf", csrf))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/pickings/" + picking.getIdPicking()));
        assertEquals(EstadoPicking.EN_PROCESO,
                pickingRepository.findById(picking.getIdPicking()).orElseThrow().getEstado());

        mockMvc.perform(post("/pickings/{id}/recoger", picking.getIdPicking())
                        .session(session)
                        .param("_csrf", csrf)
                        .param("idDetalleSolicitud", linea.getIdDetalleSolicitud().toString())
                        .param("idExistencia", idExistencia.toString())
                        .param("cantidadRecogida", "1"))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/pickings/{id}/completar", picking.getIdPicking())
                        .session(session)
                        .param("_csrf", csrf))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/pickings#despachos"));
        assertEquals(EstadoPicking.COMPLETADO,
                pickingRepository.findById(picking.getIdPicking()).orElseThrow().getEstado());
        mockMvc.perform(get("/pickings/{id}", picking.getIdPicking()).session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("COMPLETADO")));

        mockMvc.perform(get("/pickings").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(picking.getCodigoPicking())))
                .andExpect(content().string(containsString("PENDIENTE DE CAMIÓN")));
        Usuario admin = usuarioRepository.findByCorreo("admin@negociar.com").orElseThrow();
        MockHttpSession sesionAdmin = new MockHttpSession();
        sesionAdmin.setAttribute("usuarioLogueado", admin);
        mockMvc.perform(get("/pickings").session(sesionAdmin))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Asignar despacho")));
        Long idPicking = picking.getIdPicking();
        mockMvc.perform(get("/pickings/{id}", idPicking).session(sesionAdmin))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Asignar camión")))
                .andExpect(content().string(containsString(camion.getPlaca())))
                .andExpect(content().string(not(containsString(camionPequeno.getPlaca()))));
        String csrfAdmin = obtenerTokenCsrf(sesionAdmin);
        Existencia saldoAntesDeAsignar = existenciaRepository.findById(idExistencia).orElseThrow();

        mockMvc.perform(post("/pickings/{id}/despachar", idPicking)
                        .session(session)
                        .param("_csrf", csrf)
                        .param("direccionDespacho", "Av. Destino de prueba 123")
                        .param("idCamionConfirmado", camion.getIdCamion().toString()))
                .andExpect(redirectedUrl("/pickings/" + idPicking))
                .andExpect(flash().attribute("error", containsString("debe asignar un camión")));

        mockMvc.perform(post("/pickings/{id}/asignar-camion", idPicking)
                        .session(session)
                        .param("_csrf", csrf)
                        .param("idCamion", camion.getIdCamion().toString()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/pickings/{id}/asignar-camion", idPicking)
                        .session(sesionAdmin)
                        .param("_csrf", csrfAdmin)
                        .param("idCamion", camionPequeno.getIdCamion().toString()))
                .andExpect(redirectedUrl("/pickings/" + idPicking))
                .andExpect(flash().attribute("error", containsString("supera la capacidad")));
        assertNull(pickingRepository.findById(idPicking).orElseThrow().getCamion());

        mockMvc.perform(post("/pickings/{id}/asignar-camion", idPicking)
                        .session(sesionAdmin)
                        .param("_csrf", csrfAdmin)
                        .param("idCamion", camion.getIdCamion().toString()))
                .andExpect(redirectedUrl("/pickings/" + idPicking))
                .andExpect(flash().attributeExists("exito"));
        Picking conCamion = pickingRepository.findById(idPicking).orElseThrow();
        assertEquals(EstadoPicking.COMPLETADO, conCamion.getEstado());
        assertEquals(camion.getIdCamion(), conCamion.getCamion().getIdCamion());
        Existencia saldoConCamion = existenciaRepository.findById(idExistencia).orElseThrow();
        assertEquals(saldoAntesDeAsignar.getStockFisico(), saldoConCamion.getStockFisico());
        assertEquals(saldoAntesDeAsignar.getStockReservado(), saldoConCamion.getStockReservado());

        mockMvc.perform(get("/pickings/{id}", idPicking).session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Camión asignado por el administrador")))
                .andExpect(content().string(containsString(camion.getPlaca())))
                .andExpect(content().string(not(containsString("name=\"idCamion\""))));
        mockMvc.perform(post("/pickings/{id}/despachar", idPicking)
                        .session(session)
                        .param("_csrf", csrf)
                        .param("direccionDespacho", "Av. Destino de prueba 123")
                        .param("idCamionConfirmado", camionPequeno.getIdCamion().toString()))
                .andExpect(redirectedUrl("/pickings/" + idPicking))
                .andExpect(flash().attribute("error", containsString("Revisa el camión asignado")));

        camionService.cambiarEstado(camion.getIdCamion(), false);
        mockMvc.perform(post("/pickings/{id}/despachar", idPicking)
                        .session(session)
                        .param("_csrf", csrf)
                        .param("direccionDespacho", "Av. Destino de prueba 123")
                        .param("idCamionConfirmado", camion.getIdCamion().toString()))
                .andExpect(redirectedUrl("/pickings/" + idPicking))
                .andExpect(flash().attribute("error", containsString("inactivo")));
        camionService.cambiarEstado(camion.getIdCamion(), true);
        mockMvc.perform(post("/pickings/{id}/despachar", idPicking)
                        .session(session)
                        .param("_csrf", csrf)
                        .param("direccionDespacho", "Av. Destino de prueba 123")
                        .param("idCamionConfirmado", camion.getIdCamion().toString()))
                .andExpect(redirectedUrl("/pickings#despachos"));
        Picking despachoConfirmado = pickingRepository.findById(picking.getIdPicking()).orElseThrow();
        assertEquals(EstadoPicking.CONFIRMADO, despachoConfirmado.getEstado());
        assertEquals(camion.getIdCamion(), despachoConfirmado.getCamion().getIdCamion());
        assertEquals(0, despachoConfirmado.getPesoTotalKg().compareTo(pesoEsperado));
        assertEquals("Av. Destino de prueba 123", despachoConfirmado.getDireccionDespacho());
        mockMvc.perform(get("/pickings").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(picking.getCodigoPicking())))
                .andExpect(content().string(containsString("DESPACHADO")));
        mockMvc.perform(get("/pickings/{id}", picking.getIdPicking()).session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("CONFIRMADO")))
                .andExpect(content().string(containsString(camion.getPlaca())))
                .andExpect(content().string(containsString(pesoEsperado + " kg")))
                .andExpect(content().string(containsString("Av. Destino de prueba 123")));
    }

    @Test
    void movementCsvIncludesDetailsForLocalDateTimeRangeAndRejectsReversedRange() throws Exception {
        Usuario admin = usuarioRepository.findByCorreo("admin@negociar.com").orElseThrow();
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("usuarioLogueado", admin);

        String documento = "TEST-" + UUID.randomUUID();
        MovimientoInventario movimiento = new MovimientoInventario();
        movimiento.setTipoMovimiento(TipoMovimiento.SALIDA);
        movimiento.setEstado(EstadoMovimiento.CONFIRMADO);
        movimiento.setFechaMovimiento(OffsetDateTime.now());
        movimiento.setDocumentoReferencia(documento);
        movimiento.setUsuario(admin);
        movimiento = movimientoRepository.save(movimiento);

        Existencia existencia = existenciaRepository.findAll().getFirst();
        DetalleMovimiento detalle = new DetalleMovimiento();
        detalle.setMovimiento(movimiento);
        detalle.setExistencia(existencia);
        detalle.setOperacion(OperacionDetalle.RESTA);
        detalle.setCantidad(1L);
        detalleMovimientoRepository.save(detalle);

        mockMvc.perform(get("/movimientos/{id}", movimiento.getIdMovimiento()).session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Líneas de Detalle del Movimiento")))
                .andExpect(content().string(containsString("Stock físico actual")));

        ZoneId lima = ZoneId.of("America/Lima");
        LocalDateTime desde = LocalDateTime.now(lima).minusMinutes(1);
        LocalDateTime hasta = LocalDateTime.now(lima).plusMinutes(1);
        mockMvc.perform(get("/reportes/movimientos/csv")
                        .session(session)
                        .param("desde", desde.toString())
                        .param("hasta", hasta.toString()))
                .andExpect(status().isOk());
        String csv = mockMvc.perform(get("/reportes/movimientos/csv")
                        .session(session)
                        .param("desde", desde.toString())
                        .param("hasta", hasta.toString()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(csv.contains(documento));
        assertTrue(csv.contains(",RESTA,1"));

        mockMvc.perform(get("/reportes/movimientos/csv")
                        .session(session)
                        .param("desde", hasta.toString())
                        .param("hasta", desde.toString()))
                .andExpect(status().isBadRequest());
    }

    private SolicitudDistribucion solicitud(String destino) {
        SolicitudDistribucion solicitud = new SolicitudDistribucion();
        solicitud.setDestino(destino);
        return solicitud;
    }

    private String obtenerTokenCsrf(MockHttpSession session) throws Exception {
        String contenido = mockMvc.perform(get("/pickings").session(session))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return obtenerTokenCsrfEnContenido(contenido);
    }

    private String obtenerTokenCsrfEnContenido(String contenido) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("name=\"_csrf\" value=\"([^\"]+)\"")
                .matcher(contenido);
        assertTrue(matcher.find());
        return matcher.group(1);
    }

    private String obtenerFormulario(String html, String action) {
        int inicioAccion = html.indexOf("action=\"" + action + "\"");
        assertTrue(inicioAccion >= 0, "No se encontró el formulario con action " + action);
        int inicioFormulario = html.lastIndexOf("<form", inicioAccion);
        int finFormulario = html.indexOf("</form>", inicioAccion);
        assertTrue(inicioFormulario >= 0 && finFormulario >= inicioAccion,
                "No se pudo leer el formulario con action " + action);
        return html.substring(inicioFormulario, finFormulario);
    }
}
