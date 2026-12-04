package com.grupo05.negociar.service.movimiento.impl;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.common.observability.NegociarMetrics;
import com.grupo05.negociar.model.entidades.catalogo.Proveedor;
import com.grupo05.negociar.model.entidades.inventario.Existencia;
import com.grupo05.negociar.model.entidades.inventario.Lote;
import com.grupo05.negociar.model.entidades.movimiento.DetalleMovimiento;
import com.grupo05.negociar.model.entidades.movimiento.MovimientoInventario;
import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import com.grupo05.negociar.model.enums.EstadoMovimiento;
import com.grupo05.negociar.model.enums.OperacionDetalle;
import com.grupo05.negociar.model.enums.TipoMovimiento;
import com.grupo05.negociar.repository.catalogo.ProveedorRepository;
import com.grupo05.negociar.repository.inventario.ExistenciaRepository;
import com.grupo05.negociar.repository.movimiento.DetalleMovimientoRepository;
import com.grupo05.negociar.repository.movimiento.MovimientoInventarioRepository;
import com.grupo05.negociar.repository.seguridad.UsuarioRepository;
import com.grupo05.negociar.service.inventario.ExistenciaService;
import com.grupo05.negociar.service.inventario.LoteService;
import com.grupo05.negociar.service.movimiento.MovimientoService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MovimientoServiceImpl implements MovimientoService {

    private static final Logger log = LoggerFactory.getLogger(MovimientoServiceImpl.class);

    private final MovimientoInventarioRepository movimientoInventarioRepository;
    private final DetalleMovimientoRepository detalleMovimientoRepository;
    private final ExistenciaRepository existenciaRepository;
    private final ExistenciaService existenciaService;
    private final LoteService loteService;
    private final ProveedorRepository proveedorRepository;
    private final UsuarioRepository usuarioRepository;
    private final com.grupo05.negociar.repository.catalogo.ProductoProveedorRepository productoProveedorRepository;
    private final com.grupo05.negociar.repository.catalogo.ProductoRepository productoRepository;
    private final com.grupo05.negociar.repository.catalogo.UbicacionRepository ubicacionRepository;
    private final jakarta.persistence.EntityManager entityManager;
    private final NegociarMetrics negociarMetrics;

    @Override
    @Transactional
    public MovimientoInventario registrarEntrada(Long idProducto, Long idProveedor, String codigoLote,
                                                 LocalDate fechaFab, LocalDate fechaVto,
                                                 Long idUbicacion, long cantidad,
                                                 String documentoReferencia, String observacion,
                                                 Long idUsuario) {
        if (cantidad <= 0) {
            throw new ReglaNegocioException("La cantidad a ingresar debe ser un entero positivo mayor a cero");
        }
        Operacion operacion = prepararOperacion(TipoMovimiento.ENTRADA, idUsuario, documentoReferencia,
                idProducto, idProveedor, codigoLote == null ? null : codigoLote.trim().toUpperCase(),
                fechaFab, fechaVto, idUbicacion, cantidad, observacion);
        MovimientoInventario previo = recuperarOperacion(operacion);
        if (previo != null) {
            log.info("movimiento_idempotente tipo=ENTRADA idMovimiento={} userId={}",
                    previo.getIdMovimiento(), idUsuario);
            return previo;
        }

        validarProductoYUbicacion(idProducto, idUbicacion);
        Usuario usuario = operacion.usuario();
        if (idProveedor == null) throw new ReglaNegocioException("Selecciona un proveedor activo asociado al producto");
        Proveedor proveedor = proveedorRepository.findById(idProveedor)
                .filter(p -> Boolean.TRUE.equals(p.getEstado()))
                .orElseThrow(() -> new ReglaNegocioException("El proveedor no existe o está inactivo"));
        productoProveedorRepository.findByProducto_IdProductoAndProveedor_IdProveedor(idProducto, idProveedor)
                .filter(asociacion -> Boolean.TRUE.equals(asociacion.getEstado()))
                .orElseThrow(() -> new ReglaNegocioException("El proveedor no tiene una asociación activa con el producto"));

        // RF05 & RF15: Validación y registro/obtención de lote
        Lote lote = loteService.registrarOObtener(idProducto, codigoLote, fechaFab, fechaVto, observacion);

        // RF07: Obtener o crear existencia y actualizar stock atómicamente
        Existencia existencia = existenciaService.obtenerOCrear(idProducto, lote.getIdLote(), idUbicacion);
        existenciaService.modificarStockFisico(existencia.getIdExistencia(), cantidad);

        // Cabecera de movimiento
        MovimientoInventario movimiento = new MovimientoInventario();
        movimiento.setTipoMovimiento(TipoMovimiento.ENTRADA);
        movimiento.setEstado(EstadoMovimiento.CONFIRMADO);
        movimiento.setFechaMovimiento(OffsetDateTime.now());
        movimiento.setDocumentoReferencia(documentoReferencia);
        movimiento.setObservacion(observacion);
        movimiento.setUsuario(usuario);
        movimiento.setProveedor(proveedor);
        movimiento.setClaveIdempotencia(operacion.clave());
        movimiento.setHuellaPeticion(operacion.huella());

        MovimientoInventario guardado = movimientoInventarioRepository.save(movimiento);

        // Detalle de movimiento
        DetalleMovimiento detalle = new DetalleMovimiento();
        detalle.setMovimiento(guardado);
        detalle.setExistencia(existencia);
        detalle.setOperacion(OperacionDetalle.SUMA);
        detalle.setCantidad(cantidad);

        detalleMovimientoRepository.save(detalle);
        negociarMetrics.registrarMovimiento("ENTRADA");
        log.info("movimiento_confirmado tipo=ENTRADA idMovimiento={} idProducto={} idUbicacion={} cantidad={} userId={}",
                guardado.getIdMovimiento(), idProducto, idUbicacion, cantidad, idUsuario);

        return guardado;
    }

    @Override
    @Transactional
    public MovimientoInventario registrarSalidaDirectaFEFO(Long idProducto, Long idUbicacion, long cantidadTotal,
                                                           String documentoReferencia, String observacion,
                                                           Long idUsuario) {
        if (cantidadTotal <= 0) {
            throw new ReglaNegocioException("La cantidad a retirar debe ser un entero positivo mayor a cero");
        }
        Operacion operacion = prepararOperacion(TipoMovimiento.SALIDA, idUsuario, documentoReferencia,
                idProducto, idUbicacion, cantidadTotal, observacion);
        MovimientoInventario previo = recuperarOperacion(operacion);
        if (previo != null) {
            log.info("movimiento_idempotente tipo=SALIDA idMovimiento={} userId={}",
                    previo.getIdMovimiento(), idUsuario);
            return previo;
        }
        validarProductoYUbicacion(idProducto, idUbicacion);

        // RF06: Selección FEFO/FIFO de stock disponible libre
        List<Existencia> existenciasElegibles = existenciaRepository.findStockDisponibleFefoFifo(
                idProducto, idUbicacion, com.grupo05.negociar.common.config.FechaNegocio.hoy());

        long stockLibreTotal = existenciasElegibles.stream()
                .mapToLong(e -> e.getStockFisico() - e.getStockReservado())
                .sum();

        if (stockLibreTotal < cantidadTotal) {
            throw new ReglaNegocioException("Stock insuficiente para realizar la salida. Disponible: " + stockLibreTotal + ", Solicitado: " + cantidadTotal);
        }

        Usuario usuario = operacion.usuario();

        MovimientoInventario movimiento = new MovimientoInventario();
        movimiento.setTipoMovimiento(TipoMovimiento.SALIDA);
        movimiento.setEstado(EstadoMovimiento.CONFIRMADO);
        movimiento.setFechaMovimiento(OffsetDateTime.now());
        movimiento.setDocumentoReferencia(documentoReferencia);
        movimiento.setObservacion(observacion);
        movimiento.setUsuario(usuario);
        movimiento.setClaveIdempotencia(operacion.clave());
        movimiento.setHuellaPeticion(operacion.huella());

        MovimientoInventario guardado = movimientoInventarioRepository.save(movimiento);

        long pendientePorDescontar = cantidadTotal;
        List<DetalleMovimiento> detalles = new ArrayList<>();

        for (Existencia existencia : existenciasElegibles) {
            if (pendientePorDescontar == 0) break;

            long disponibleEnLote = existencia.getStockFisico() - existencia.getStockReservado();
            long aDescontar = Math.min(disponibleEnLote, pendientePorDescontar);

            // Modificación atómica
            existenciaService.modificarStockFisico(existencia.getIdExistencia(), -aDescontar);

            DetalleMovimiento detalle = new DetalleMovimiento();
            detalle.setMovimiento(guardado);
            detalle.setExistencia(existencia);
            detalle.setOperacion(OperacionDetalle.RESTA);
            detalle.setCantidad(aDescontar);
            detalles.add(detalle);

            pendientePorDescontar -= aDescontar;
        }

        detalleMovimientoRepository.saveAll(detalles);
        negociarMetrics.registrarMovimiento("SALIDA");
        log.info("movimiento_confirmado tipo=SALIDA idMovimiento={} idProducto={} idUbicacion={} cantidad={} userId={}",
                guardado.getIdMovimiento(), idProducto, idUbicacion, cantidadTotal, idUsuario);
        return guardado;
    }

    @Override
    public Page<MovimientoInventario> listarHistorial(Pageable pageable) {
        return movimientoInventarioRepository.findAll(pageable);
    }

    private void validarProductoYUbicacion(Long idProducto, Long idUbicacion) {
        productoRepository.findById(idProducto).filter(p -> Boolean.TRUE.equals(p.getEstado()))
                .orElseThrow(() -> new ReglaNegocioException("Producto no encontrado o inactivo"));
        var ubicacion = ubicacionRepository.findByIdWithLock(idUbicacion)
                .orElseThrow(() -> new ReglaNegocioException("Ubicación no encontrada o inactiva"));
        // El mismo bloqueo coordina recepción/salida con la desactivación de la ubicación.
        entityManager.refresh(ubicacion, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (!Boolean.TRUE.equals(ubicacion.getEstado())) {
            throw new ReglaNegocioException("Ubicación no encontrada o inactiva");
        }
    }

    private record Operacion(Usuario usuario, String clave, String huella) { }

    private Operacion prepararOperacion(TipoMovimiento tipo, Long idUsuario, String referencia, Object... datos) {
        if (referencia == null || referencia.isBlank() || referencia.trim().length() > 100) {
            throw new ReglaNegocioException("Ingresa una referencia única de hasta 100 caracteres; reutilízala solo para reintentar la misma operación");
        }
        if (idUsuario == null) throw new ReglaNegocioException("Se requiere un usuario autenticado");
        // Serializa los reintentos del mismo actor, incluso si intentan reutilizar la referencia con otro producto.
        Usuario usuario = usuarioRepository.findByIdWithLock(idUsuario)
                .filter(u -> Boolean.TRUE.equals(u.getEstado()))
                .orElseThrow(() -> new ReglaNegocioException("Usuario no encontrado o inactivo"));
        return new Operacion(usuario, huella(tipo, idUsuario, referencia.trim()), huella(datos));
    }

    private MovimientoInventario recuperarOperacion(Operacion operacion) {
        var previo = movimientoInventarioRepository.findByClaveIdempotencia(operacion.clave()).orElse(null);
        if (previo != null && !operacion.huella().equals(previo.getHuellaPeticion())) {
            throw new ReglaNegocioException("La referencia ya identifica una operación con otros datos");
        }
        return previo;
    }

    private String huella(Object... valores) {
        StringBuilder canonico = new StringBuilder();
        for (Object valor : valores) {
            String texto = valor == null ? null : valor.toString();
            canonico.append(texto == null ? -1 : texto.length()).append(':');
            if (texto != null) canonico.append(texto);
        }
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(canonico.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public MovimientoInventario obtenerPorId(Long id) {
        return movimientoInventarioRepository.findById(id)
                .orElseThrow(() -> new ReglaNegocioException("Movimiento no encontrado con ID: " + id));
    }
}
