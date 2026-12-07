package com.grupo05.negociar.service.distribucion.impl;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.common.observability.NegociarMetrics;
import com.grupo05.negociar.model.entidades.catalogo.Camion;
import com.grupo05.negociar.model.entidades.distribucion.DetallePicking;
import com.grupo05.negociar.model.entidades.distribucion.DetalleSolicitud;
import com.grupo05.negociar.model.entidades.distribucion.Picking;
import com.grupo05.negociar.model.entidades.distribucion.SolicitudDistribucion;
import com.grupo05.negociar.model.entidades.inventario.Existencia;
import com.grupo05.negociar.model.entidades.inventario.ReservaInventario;
import com.grupo05.negociar.model.entidades.movimiento.DetalleMovimiento;
import com.grupo05.negociar.model.entidades.movimiento.MovimientoInventario;
import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import com.grupo05.negociar.model.enums.*;
import com.grupo05.negociar.repository.distribucion.DetallePickingRepository;
import com.grupo05.negociar.repository.distribucion.DetalleSolicitudRepository;
import com.grupo05.negociar.repository.distribucion.PickingRepository;
import com.grupo05.negociar.repository.distribucion.SolicitudDistribucionRepository;
import com.grupo05.negociar.repository.catalogo.CamionRepository;
import com.grupo05.negociar.repository.inventario.ExistenciaRepository;
import com.grupo05.negociar.repository.inventario.ReservaInventarioRepository;
import com.grupo05.negociar.repository.movimiento.DetalleMovimientoRepository;
import com.grupo05.negociar.repository.movimiento.MovimientoInventarioRepository;
import com.grupo05.negociar.repository.seguridad.UsuarioRepository;
import com.grupo05.negociar.service.distribucion.PickingService;
import com.grupo05.negociar.service.distribucion.dto.ProgresoLineaPickingDTO;
import com.grupo05.negociar.service.inventario.ExistenciaService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PickingServiceImpl implements PickingService {

    private static final Logger log = LoggerFactory.getLogger(PickingServiceImpl.class);

    private final PickingRepository pickingRepository;
    private final DetallePickingRepository detallePickingRepository;
    private final SolicitudDistribucionRepository solicitudRepository;
    private final DetalleSolicitudRepository detalleSolicitudRepository;
    private final ExistenciaRepository existenciaRepository;
    private final ExistenciaService existenciaService;
    private final ReservaInventarioRepository reservaInventarioRepository;
    private final MovimientoInventarioRepository movimientoInventarioRepository;
    private final DetalleMovimientoRepository detalleMovimientoRepository;
    private final UsuarioRepository usuarioRepository;
    private final CamionRepository camionRepository;
    private final NegociarMetrics negociarMetrics;

    @Override
    @Transactional
    public Picking crearPicking(Long idSolicitud, String responsable) {
        if (responsable != null && responsable.length() > 150) {
            throw new ReglaNegocioException("El responsable no debe exceder 150 caracteres");
        }
        SolicitudDistribucion solicitud = solicitudRepository.findById(idSolicitud)
                .orElseThrow(() -> new ReglaNegocioException("Solicitud no encontrada con ID: " + idSolicitud));

        if (solicitud.getEstado() == EstadoSolicitud.COMPLETADA || solicitud.getEstado() == EstadoSolicitud.CANCELADA) {
            throw new ReglaNegocioException("No se puede iniciar picking sobre una solicitud " + solicitud.getEstado());
        }
        boolean tienePickingAbierto = pickingRepository.findBySolicitud_IdSolicitud(idSolicitud).stream()
                .anyMatch(picking -> picking.getEstado() == EstadoPicking.PENDIENTE
                        || picking.getEstado() == EstadoPicking.ACEPTADO
                        || picking.getEstado() == EstadoPicking.EN_PROCESO
                        || picking.getEstado() == EstadoPicking.COMPLETADO);
        if (tienePickingAbierto) {
            throw new ReglaNegocioException("La solicitud ya tiene un picking pendiente o listo para despacho");
        }

        Picking picking = new Picking();
        picking.setCodigoPicking(com.grupo05.negociar.common.config.CodigoOperacion.nuevo("PICK-"));
        picking.setSolicitud(solicitud);
        picking.setResponsable(responsable);
        picking.setEstado(EstadoPicking.PENDIENTE);
        picking.setFechaInicio(OffsetDateTime.now());

        solicitud.setEstado(EstadoSolicitud.EN_PROCESO);
        solicitudRepository.save(solicitud);

        return pickingRepository.save(picking);
    }

    @Override
    @Transactional
    public void asignarResponsable(Long idPicking, String responsable) {
        if (responsable == null || responsable.isBlank() || responsable.length() > 150) {
            throw new ReglaNegocioException("Selecciona un almacenero responsable");
        }
        Picking picking = obtenerPorIdConBloqueo(idPicking);
        if (picking.getEstado() == EstadoPicking.CONFIRMADO
                || picking.getEstado() == EstadoPicking.DESPACHADO_PARCIAL
                || picking.getEstado() == EstadoPicking.CANCELADO) {
            throw new ReglaNegocioException("Esta orden ya está cerrada");
        }
        picking.setResponsable(responsable.trim());
        pickingRepository.save(picking);
    }

    @Override
    @Transactional
    public void aceptarPicking(Long idPicking) {
        Picking picking = obtenerPorIdConBloqueo(idPicking);
        if (picking.getEstado() != EstadoPicking.PENDIENTE) {
            throw new ReglaNegocioException("Solo se puede aceptar un picking pendiente");
        }
        picking.setEstado(EstadoPicking.ACEPTADO);
        picking.setFechaAceptacion(OffsetDateTime.now());
        pickingRepository.save(picking);
    }

    @Override
    @Transactional
    public void registrarRecogidaYReserva(Long idPicking, Long idDetalleSolicitud, Long idExistencia, long cantidadRecogida) {
        if (cantidadRecogida <= 0) {
            throw new ReglaNegocioException("La cantidad recogida debe ser mayor a cero");
        }

        Picking picking = obtenerPorIdConBloqueo(idPicking);
        if (picking.getEstado() != EstadoPicking.ACEPTADO
                && picking.getEstado() != EstadoPicking.EN_PROCESO) {
            throw new ReglaNegocioException("No se puede agregar recogidas a un picking en estado " + picking.getEstado());
        }

        DetalleSolicitud detalleSolicitud = detalleSolicitudRepository.findById(idDetalleSolicitud)
                .orElseThrow(() -> new ReglaNegocioException("Línea de solicitud no encontrada"));

        if (!detalleSolicitud.getSolicitud().getIdSolicitud().equals(picking.getSolicitud().getIdSolicitud())) {
            throw new ReglaNegocioException("La línea no pertenece a la solicitud asociada al picking");
        }
        long cantidadSolicitada = detalleSolicitud.getCantidadSolicitada();
        long cantidadYaComprometida = obtenerCantidadReservadaOConsumida(detalleSolicitud);
        if (cantidadRecogida > cantidadSolicitada - cantidadYaComprometida) {
            throw new ReglaNegocioException("La cantidad recogida supera lo que falta para completar la línea solicitada");
        }

        Existencia existencia = existenciaRepository.findById(idExistencia)
                .orElseThrow(() -> new ReglaNegocioException("Existencia no encontrada"));

        if (!existencia.getProducto().getIdProducto().equals(detalleSolicitud.getProducto().getIdProducto())) {
            throw new ReglaNegocioException("El producto de la existencia no coincide con el producto solicitado");
        }
        if (!Boolean.TRUE.equals(existencia.getLote().getEstado())) {
            throw new ReglaNegocioException("No se puede recoger de un lote inactivo");
        }
        if (com.grupo05.negociar.common.config.FechaNegocio.vencido(existencia.getLote().getFechaVencimiento())) {
            throw new ReglaNegocioException("No se puede recoger de un lote vencido");
        }

        long disponibleLibre = existencia.getStockFisico() - existencia.getStockReservado();
        if (disponibleLibre < cantidadRecogida) {
            throw new ReglaNegocioException("Stock libre insuficiente en la ubicación elegida. Libre: " + disponibleLibre + ", Solicitado: " + cantidadRecogida);
        }

        // Bloquear ubicación y saldo antes de insertar referencias a la existencia.
        // Así se conserva el orden ubicación -> existencia también frente a una recepción.
        existenciaService.modificarStockReservado(idExistencia, cantidadRecogida);

        DetallePicking detallePicking = new DetallePicking();
        detallePicking.setPicking(picking);
        detallePicking.setDetalleSolicitud(detalleSolicitud);
        detallePicking.setExistencia(existencia);
        detallePicking.setProducto(existencia.getProducto());
        detallePicking.setCantidadRequerida(cantidadRecogida);
        detallePicking.setCantidadRecogida(cantidadRecogida);
        detallePicking.setEstado(EstadoDetallePicking.RECOGIDO);

        DetallePicking detalleGuardado = detallePickingRepository.save(detallePicking);

        ReservaInventario reserva = new ReservaInventario();
        reserva.setExistencia(existencia);
        reserva.setDetallePicking(detalleGuardado);
        reserva.setCantidad(cantidadRecogida);
        reserva.setEstado(EstadoReserva.ACTIVA);
        reserva.setFechaReserva(OffsetDateTime.now());

        reservaInventarioRepository.save(reserva);

        picking.setEstado(EstadoPicking.EN_PROCESO);
        pickingRepository.save(picking);
    }

    @Override
    @Transactional
    public void completarPicking(Long idPicking, boolean permitirParcial) {
        Picking picking = obtenerPorIdConBloqueo(idPicking);
        if (picking.getEstado() != EstadoPicking.EN_PROCESO) {
            throw new ReglaNegocioException("Solo se puede completar un picking que esté en proceso");
        }

        List<DetallePicking> detalles = detallePickingRepository.findByPicking_IdPicking(idPicking);
        if (detalles.isEmpty() || detalles.stream().noneMatch(detalle ->
                obtenerCantidadActivaEnPicking(detalle.getDetalleSolicitud(), idPicking) > 0)) {
            throw new ReglaNegocioException("Registra las recogidas antes de completar el picking");
        }

        List<DetalleSolicitud> lineas = detalleSolicitudRepository
                .findBySolicitud_IdSolicitud(picking.getSolicitud().getIdSolicitud());
        boolean hayPendientes = false;
        for (DetalleSolicitud linea : lineas) {
            long cantidadDisponible = sumarCantidad(
                    obtenerCantidadConsumida(linea),
                    obtenerCantidadActivaEnPicking(linea, idPicking));
            if (cantidadDisponible < linea.getCantidadSolicitada()) {
                hayPendientes = true;
            }
        }
        if (hayPendientes && !permitirParcial) {
            throw new ReglaNegocioException(
                    "Aún faltan unidades. Registra el faltante o elige cerrar este picking como parcial");
        }

        picking.setEstado(EstadoPicking.COMPLETADO);
        pickingRepository.save(picking);
    }

    @Override
    @Transactional
    public void asignarCamion(Long idPicking, Long idCamion) {
        Picking picking = obtenerPorIdConBloqueo(idPicking);
        if (picking.getEstado() != EstadoPicking.COMPLETADO) {
            throw new ReglaNegocioException("Solo se puede asignar un camión a un despacho pendiente");
        }
        if (idCamion == null) {
            throw new ReglaNegocioException("Selecciona un camión para el despacho");
        }
        Camion camion = obtenerCamionActivo(idCamion);
        List<DetallePicking> detalles = detallePickingRepository.findByPicking_IdPicking(idPicking);
        BigDecimal peso = calcularPesoReservado(obtenerReservasActivas(detalles));
        validarCapacidad(camion, peso);

        picking.setCamion(camion);
        pickingRepository.save(picking);
        log.info("picking_camion_asignado idPicking={} idCamion={} pesoEstimadoKg={}",
                idPicking, camion.getIdCamion(), peso);
    }

    @Override
    @Transactional
    public void confirmarDespacho(Long idPicking, Long idUsuario, String direccionDespacho, Long idCamionConfirmado) {
        Picking picking = obtenerPorIdConBloqueo(idPicking);
        if (picking.getEstado() != EstadoPicking.COMPLETADO) {
            throw new ReglaNegocioException("Solo se pueden despachar órdenes con el picking completado");
        }
        if (direccionDespacho == null || direccionDespacho.isBlank()
                || direccionDespacho.trim().length() > 500) {
            throw new ReglaNegocioException("Ingresa una dirección de despacho de hasta 500 caracteres");
        }

        List<DetallePicking> detalles = detallePickingRepository.findByPicking_IdPicking(idPicking);
        if (detalles.isEmpty()) {
            throw new ReglaNegocioException("El picking no tiene unidades recogidas para despachar");
        }

        Usuario usuario = idUsuario != null
                ? usuarioRepository.findById(idUsuario)
                    .orElseThrow(() -> new ReglaNegocioException("Usuario de despacho no encontrado"))
                : null;
        if (usuario == null) {
            throw new ReglaNegocioException("No se pudo identificar al almacenero que confirma el despacho");
        }
        if (picking.getResponsable() == null
                || !picking.getResponsable().equalsIgnoreCase(usuario.getCorreo())) {
            throw new ReglaNegocioException("La orden ya no está asignada a tu cuenta");
        }
        if (picking.getCamion() == null) {
            throw new ReglaNegocioException("El administrador debe asignar un camión antes de confirmar el despacho");
        }
        Long idCamionAsignado = picking.getCamion().getIdCamion();
        if (!idCamionAsignado.equals(idCamionConfirmado)) {
            throw new ReglaNegocioException("Revisa el camión asignado y vuelve a confirmar el despacho");
        }
        Camion camion = obtenerCamionActivo(idCamionAsignado);

        List<ReservaInventario> reservasActivas = obtenerReservasActivas(detalles);
        reservasActivas.sort(Comparator
                .comparing((ReservaInventario reserva) -> reserva.getExistencia().getIdExistencia())
                .thenComparing(ReservaInventario::getIdReserva));
        BigDecimal pesoTotal = calcularPesoReservado(reservasActivas);
        validarCapacidad(camion, pesoTotal);
        for (ReservaInventario reserva : reservasActivas) {
            Existencia existencia = reserva.getExistencia();
            if (!Boolean.TRUE.equals(existencia.getLote().getEstado())
                    || com.grupo05.negociar.common.config.FechaNegocio.vencido(existencia.getLote().getFechaVencimiento())) {
                throw new ReglaNegocioException("No se puede despachar el lote "
                        + existencia.getLote().getCodigoLote() + " porque está vencido");
            }
        }

        MovimientoInventario movimiento = new MovimientoInventario();
        movimiento.setTipoMovimiento(TipoMovimiento.SALIDA);
        movimiento.setEstado(EstadoMovimiento.CONFIRMADO);
        movimiento.setFechaMovimiento(OffsetDateTime.now());
        movimiento.setDocumentoReferencia("DESPACHO-" + picking.getCodigoPicking());
        movimiento.setObservacion("Despacho asociado a orden " + picking.getCodigoPicking());
        movimiento.setUsuario(usuario);

        MovimientoInventario movimientoGuardado = movimientoInventarioRepository.save(movimiento);

        List<DetalleMovimiento> detallesMovimiento = new ArrayList<>();

        for (ReservaInventario reserva : reservasActivas) {
            reserva.setEstado(EstadoReserva.CONSUMIDA);
            reserva.setFechaCierre(OffsetDateTime.now());
            reservaInventarioRepository.save(reserva);

            Existencia existencia = reserva.getExistencia();
            existenciaService.consumirStockReservado(existencia.getIdExistencia(), reserva.getCantidad());

            DetalleMovimiento dm = new DetalleMovimiento();
            dm.setMovimiento(movimientoGuardado);
            dm.setExistencia(existencia);
            dm.setOperacion(OperacionDetalle.RESTA);
            dm.setCantidad(reserva.getCantidad());
            detallesMovimiento.add(dm);
        }

        for (DetallePicking dp : detalles) {
            dp.setEstado(EstadoDetallePicking.CONFIRMADO);
            detallePickingRepository.save(dp);
        }

        detalleMovimientoRepository.saveAll(detallesMovimiento);

        SolicitudDistribucion solicitud = picking.getSolicitud();
        boolean solicitudCompleta = true;
        List<DetalleSolicitud> lineasSolicitud =
                detalleSolicitudRepository.findBySolicitud_IdSolicitud(solicitud.getIdSolicitud());
        for (DetalleSolicitud linea : lineasSolicitud) {
            if (obtenerCantidadConsumida(linea) < linea.getCantidadSolicitada()) {
                solicitudCompleta = false;
                break;
            }
        }
        picking.setEstado(solicitudCompleta
                ? EstadoPicking.CONFIRMADO
                : EstadoPicking.DESPACHADO_PARCIAL);
        picking.setFechaConfirmacion(OffsetDateTime.now());
        picking.setDireccionDespacho(direccionDespacho.trim());
        picking.setPesoTotalKg(pesoTotal);
        pickingRepository.save(picking);

        solicitud.setEstado(solicitudCompleta ? EstadoSolicitud.COMPLETADA : EstadoSolicitud.EN_PROCESO);
        solicitudRepository.save(solicitud);
        negociarMetrics.registrarPickingDespachado();
        log.info("picking_despachado idPicking={} codigo={} estado={} idCamion={} pesoTotalKg={} userId={}",
                idPicking, picking.getCodigoPicking(), picking.getEstado(), camion.getIdCamion(), pesoTotal, idUsuario);
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal calcularPesoDespacho(Long idPicking) {
        obtenerPorId(idPicking);
        return calcularPesoReservado(obtenerReservasActivas(
                detallePickingRepository.findByPicking_IdPicking(idPicking)));
    }

    private Camion obtenerCamionActivo(Long idCamion) {
        return camionRepository.findByIdForDispatch(idCamion)
                .filter(camion -> Boolean.TRUE.equals(camion.getEstado()))
                .orElseThrow(() -> new ReglaNegocioException(
                        "El camión no existe o está inactivo. El administrador debe asignar un camión activo"));
    }

    private void validarCapacidad(Camion camion, BigDecimal peso) {
        if (peso.compareTo(camion.getCapacidadCargaKg()) > 0) {
            throw new ReglaNegocioException("El peso del despacho (" + peso
                    + " kg) supera la capacidad del camión (" + camion.getCapacidadCargaKg() + " kg)");
        }
    }

    private BigDecimal calcularPesoReservado(List<ReservaInventario> reservasActivas) {
        if (reservasActivas.isEmpty()) {
            throw new ReglaNegocioException("El picking no tiene reservas activas para despachar");
        }
        BigDecimal pesoTotal = BigDecimal.ZERO;
        for (ReservaInventario reserva : reservasActivas) {
            BigDecimal pesoUnitario = reserva.getDetallePicking().getProducto().getPesoUnitarioKg();
            if (pesoUnitario == null || pesoUnitario.compareTo(BigDecimal.ZERO) <= 0) {
                String producto = reserva.getDetallePicking().getProducto().getNombre();
                throw new ReglaNegocioException(
                        "Registra el peso unitario en kg del producto " + producto + " antes de despachar");
            }
            pesoTotal = pesoTotal.add(pesoUnitario.multiply(BigDecimal.valueOf(reserva.getCantidad())));
        }
        return pesoTotal.setScale(3, RoundingMode.HALF_UP);
    }

    private List<ReservaInventario> obtenerReservasActivas(List<DetallePicking> detalles) {
        List<ReservaInventario> reservasActivas = new ArrayList<>();
        for (DetallePicking detalle : detalles) {
            reservaInventarioRepository.findByDetallePicking_IdDetallePicking(detalle.getIdDetallePicking())
                    .stream()
                    .filter(reserva -> reserva.getEstado() == EstadoReserva.ACTIVA)
                    .forEach(reservasActivas::add);
        }
        return reservasActivas;
    }

    @Override
    @Transactional
    public void liberarReservas(Long idPicking) {
        Picking picking = obtenerPorIdConBloqueo(idPicking);
        if (picking.getEstado() == EstadoPicking.CONFIRMADO
                || picking.getEstado() == EstadoPicking.DESPACHADO_PARCIAL) {
            throw new ReglaNegocioException("No se pueden liberar reservas de un picking ya confirmado");
        }

        List<DetallePicking> detalles = detallePickingRepository.findByPicking_IdPicking(idPicking);
        for (DetallePicking dp : detalles) {
            List<ReservaInventario> reservas = reservaInventarioRepository.findByDetallePicking_IdDetallePicking(dp.getIdDetallePicking());
            for (ReservaInventario reserva : reservas) {
                if (reserva.getEstado() == EstadoReserva.ACTIVA) {
                    reserva.setEstado(EstadoReserva.LIBERADA);
                    reserva.setFechaCierre(OffsetDateTime.now());
                    reservaInventarioRepository.save(reserva);

                    existenciaService.modificarStockReservado(reserva.getExistencia().getIdExistencia(), -reserva.getCantidad());
                }
            }
        }

        picking.setEstado(EstadoPicking.CANCELADO);
        pickingRepository.save(picking);
    }

    private long obtenerCantidadReservadaOConsumida(DetalleSolicitud detalleSolicitud) {
        long total = 0;
        for (DetallePicking detallePicking : detallePickingRepository
                .findByDetalleSolicitud_IdDetalleSolicitud(detalleSolicitud.getIdDetalleSolicitud())) {
            for (ReservaInventario reserva : reservaInventarioRepository
                    .findByDetallePicking_IdDetallePicking(detallePicking.getIdDetallePicking())) {
                if (reserva.getEstado() != EstadoReserva.LIBERADA) {
                    total = sumarCantidad(total, reserva.getCantidad());
                }
            }
        }
        return total;
    }

    private long obtenerCantidadConsumida(DetalleSolicitud detalleSolicitud) {
        long total = 0;
        for (DetallePicking detallePicking : detallePickingRepository
                .findByDetalleSolicitud_IdDetalleSolicitud(detalleSolicitud.getIdDetalleSolicitud())) {
            for (ReservaInventario reserva : reservaInventarioRepository
                    .findByDetallePicking_IdDetallePicking(detallePicking.getIdDetallePicking())) {
                if (reserva.getEstado() == EstadoReserva.CONSUMIDA) {
                    total = sumarCantidad(total, reserva.getCantidad());
                }
            }
        }
        return total;
    }

    private long obtenerCantidadActivaEnPicking(DetalleSolicitud detalleSolicitud, Long idPicking) {
        long total = 0;
        for (DetallePicking detallePicking : detallePickingRepository
                .findByDetalleSolicitud_IdDetalleSolicitud(detalleSolicitud.getIdDetalleSolicitud())) {
            if (!detallePicking.getPicking().getIdPicking().equals(idPicking)) {
                continue;
            }
            for (ReservaInventario reserva : reservaInventarioRepository
                    .findByDetallePicking_IdDetallePicking(detallePicking.getIdDetallePicking())) {
                if (reserva.getEstado() == EstadoReserva.ACTIVA) {
                    total = sumarCantidad(total, reserva.getCantidad());
                }
            }
        }
        return total;
    }

    private long sumarCantidad(long total, Long cantidad) {
        try {
            return Math.addExact(total, cantidad);
        } catch (ArithmeticException e) {
            throw new ReglaNegocioException("La cantidad total supera el límite permitido");
        }
    }

    @Override
    public Picking obtenerPorId(Long id) {
        return pickingRepository.findById(id)
                .orElseThrow(() -> new ReglaNegocioException("Picking no encontrado con ID: " + id));
    }

    private Picking obtenerPorIdConBloqueo(Long id) {
        return pickingRepository.findByIdWithLock(id)
                .orElseThrow(() -> new ReglaNegocioException("Picking no encontrado con ID: " + id));
    }

    @Override
    public List<Picking> listarPorSolicitud(Long idSolicitud) {
        return pickingRepository.findBySolicitud_IdSolicitud(idSolicitud);
    }

    @Override
    public List<Picking> listarTodos() {
        return pickingRepository.findAll();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProgresoLineaPickingDTO> obtenerProgresoLineas(Long idPicking) {
        Picking picking = obtenerPorId(idPicking);
        List<DetalleSolicitud> lineas = detalleSolicitudRepository
                .findBySolicitud_IdSolicitud(picking.getSolicitud().getIdSolicitud());
        return lineas.stream().map(linea -> {
            long cantidadDespachada = obtenerCantidadConsumida(linea);
            long cantidadRecogidaEnPicking = obtenerCantidadComprometidaEnPicking(linea, idPicking);
            long cantidadActivaEnPicking = obtenerCantidadActivaEnPicking(linea, idPicking);
            long cantidadPendiente = Math.max(0,
                    linea.getCantidadSolicitada() - cantidadDespachada - cantidadActivaEnPicking);
            return new ProgresoLineaPickingDTO(
                    linea,
                    linea.getCantidadSolicitada(),
                    cantidadDespachada,
                    cantidadRecogidaEnPicking,
                    cantidadPendiente);
        }).toList();
    }

    private long obtenerCantidadComprometidaEnPicking(DetalleSolicitud detalleSolicitud, Long idPicking) {
        long total = 0;
        for (DetallePicking detallePicking : detallePickingRepository
                .findByDetalleSolicitud_IdDetalleSolicitud(detalleSolicitud.getIdDetalleSolicitud())) {
            if (!detallePicking.getPicking().getIdPicking().equals(idPicking)) {
                continue;
            }
            for (ReservaInventario reserva : reservaInventarioRepository
                    .findByDetallePicking_IdDetallePicking(detallePicking.getIdDetallePicking())) {
                if (reserva.getEstado() != EstadoReserva.LIBERADA) {
                    total = sumarCantidad(total, reserva.getCantidad());
                }
            }
        }
        return total;
    }
}
