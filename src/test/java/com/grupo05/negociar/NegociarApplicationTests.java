package com.grupo05.negociar;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.model.entidades.distribucion.SolicitudDistribucion;
import com.grupo05.negociar.model.entidades.inventario.Existencia;
import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import com.grupo05.negociar.repository.catalogo.ProductoRepository;
import com.grupo05.negociar.repository.distribucion.DetalleSolicitudRepository;
import com.grupo05.negociar.repository.inventario.ExistenciaRepository;
import com.grupo05.negociar.service.distribucion.PickingService;
import com.grupo05.negociar.service.distribucion.SolicitudDistribucionService;
import com.grupo05.negociar.service.distribucion.dto.LineaItemSolicitudDTO;
import com.grupo05.negociar.service.seguridad.UsuarioService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;
import java.util.List;

@SpringBootTest(properties = {
		"app.jwt.secret=test-secret-with-at-least-32-characters",
		"app.seed.admin-password=Test-Admin-2026!",
		"app.seed.operator-password=Test-Operador-2026!"
})
class NegociarApplicationTests {

	@Autowired
	private UsuarioService usuarioService;

	@Autowired
	private PickingService pickingService;

	@Autowired
	private SolicitudDistribucionService solicitudService;

	@Autowired
	private ProductoRepository productoRepository;

	@Autowired
	private ExistenciaRepository existenciaRepository;

	@Autowired
	private DetalleSolicitudRepository detalleSolicitudRepository;

	@Test
	void contextLoads() {
	}

	@Test
	void publicAccountRequiresTwelveCharacterPassword() {
		Usuario usuario = new Usuario();
		usuario.setNombres("Prueba");
		usuario.setApellidos("Cuenta");
		usuario.setCorreo("prueba-corta@negociar.com");
		usuario.setPasswordHash("Clave-2026!");

		assertThrows(ReglaNegocioException.class, () -> usuarioService.registrarCuenta(usuario));
	}

	@Test
	void publicAccountRejectsPasswordExceedingBcryptUtf8ByteLimit() {
		Usuario usuario = new Usuario();
		usuario.setNombres("Prueba");
		usuario.setApellidos("Contraseña");
		usuario.setCorreo("prueba-password-bytes@negociar.com");
		usuario.setPasswordHash("Aa1!" + "🔒".repeat(18));

		assertThrows(ReglaNegocioException.class, () -> usuarioService.registrarCuenta(usuario));
	}

	@Test
	void publicAccountAcceptsPasswordAtBcryptUtf8ByteLimit() {
		Usuario usuario = new Usuario();
		usuario.setNombres("Prueba");
		usuario.setApellidos("Contraseña");
		usuario.setCorreo("prueba-password-72-bytes@negociar.com");
		usuario.setPasswordHash("Aa1!" + "x".repeat(68));

		Usuario registrado = usuarioService.registrarCuenta(usuario);

		assertTrue(registrado.getPasswordHash().startsWith("$2"));
	}

	@Test
	void publicAccountAllowsMissingDniAndHashesPassword() {
		Usuario usuario = new Usuario();
		usuario.setNombres("Prueba");
		usuario.setApellidos("Cuenta");
		usuario.setCorreo("prueba-registro@negociar.com");
		usuario.setDni("");
		usuario.setPasswordHash("Clave-Segura-2026!");

		Usuario registrado = usuarioService.registrarCuenta(usuario);

		assertNull(registrado.getDni());
		assertTrue(registrado.getPasswordHash().startsWith("$2"));
		assertDoesNotThrow(() -> usuarioService.autenticar(registrado.getCorreo(), "Clave-Segura-2026!"));
	}

	@Test
	void publicAccountRejectsDniWithMoreThanEightDigits() {
		Usuario usuario = new Usuario();
		usuario.setNombres("Prueba");
		usuario.setApellidos("DNI");
		usuario.setCorreo("prueba-dni-invalido@negociar.com");
		usuario.setDni("123456789");
		usuario.setPasswordHash("Clave-Segura-2026!");

		assertThrows(ReglaNegocioException.class, () -> usuarioService.registrarCuenta(usuario));
	}

	@Test
	void pickingCannotCollectMoreThanTheRequestedQuantity() {
		Long idProducto = productoRepository.findAll().getFirst().getIdProducto();
		Existencia existencia = existenciaRepository.findByProducto_IdProducto(idProducto).stream()
				.filter(item -> item.getStockFisico() - item.getStockReservado() > 0)
				.findFirst()
				.orElseThrow();

		LineaItemSolicitudDTO linea = new LineaItemSolicitudDTO(idProducto, 1L, null);
		SolicitudDistribucion solicitud = new SolicitudDistribucion();
		solicitud.setDestino("Destino de prueba");
		solicitud = solicitudService.registrar(solicitud, List.of(linea));
		var picking = pickingService.crearPicking(solicitud.getIdSolicitud(), "Operador de prueba");
		Long idDetalleSolicitud =
				detalleSolicitudRepository.findBySolicitud_IdSolicitud(solicitud.getIdSolicitud())
						.getFirst().getIdDetalleSolicitud();

		pickingService.aceptarPicking(picking.getIdPicking());
		pickingService.registrarRecogidaYReserva(
				picking.getIdPicking(), idDetalleSolicitud,
				existencia.getIdExistencia(), 1);
		assertThrows(ReglaNegocioException.class, () -> pickingService.registrarRecogidaYReserva(
				picking.getIdPicking(), idDetalleSolicitud,
				existencia.getIdExistencia(), 1));
	}
}
