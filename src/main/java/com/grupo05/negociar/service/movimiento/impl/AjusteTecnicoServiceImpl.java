package com.grupo05.negociar.service.movimiento.impl;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.common.observability.NegociarMetrics;
import com.grupo05.negociar.model.entidades.inventario.Existencia;
import com.grupo05.negociar.model.entidades.movimiento.AjusteTecnico;
import com.grupo05.negociar.model.entidades.movimiento.DetalleMovimiento;
import com.grupo05.negociar.model.entidades.movimiento.MovimientoInventario;
import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import com.grupo05.negociar.model.enums.EstadoMovimiento;
import com.grupo05.negociar.model.enums.OperacionDetalle;
import com.grupo05.negociar.model.enums.TipoMovimiento;
import com.grupo05.negociar.repository.movimiento.AjusteTecnicoRepository;
import com.grupo05.negociar.repository.movimiento.DetalleMovimientoRepository;
import com.grupo05.negociar.repository.movimiento.MovimientoInventarioRepository;
import com.grupo05.negociar.repository.seguridad.UsuarioRepository;
import com.grupo05.negociar.service.inventario.ExistenciaService;
import com.grupo05.negociar.service.movimiento.AjusteTecnicoService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AjusteTecnicoServiceImpl implements AjusteTecnicoService {

    private static final Logger log = LoggerFactory.getLogger(AjusteTecnicoServiceImpl.class);

    private final AjusteTecnicoRepository ajusteTecnicoRepository;
    private final MovimientoInventarioRepository movimientoInventarioRepository;
    private final DetalleMovimientoRepository detalleMovimientoRepository;
    private final ExistenciaService existenciaService;
    private final UsuarioRepository usuarioRepository;
    private final com.grupo05.negociar.repository.movimiento.SolicitudAjusteRepository solicitudAjusteRepository;
    private final NegociarMetrics negociarMetrics;

    @Override
    @Transactional
    public com.grupo05.negociar.model.entidades.movimiento.SolicitudAjuste solicitar(
            Long idExistencia, long cantidadConteo, String motivo, String observacion, Long idSolicitante) {
        Usuario solicitante = usuarioRepository.findById(idSolicitante)
                .orElseThrow(() -> new ReglaNegocioException("Solicitante no encontrado"));
        validarAdministrador(solicitante);
        Existencia existencia = existenciaService.obtenerPorIdConBloqueo(idExistencia);
        if (cantidadConteo < existencia.getStockReservado() || cantidadConteo < 0
                || cantidadConteo == existencia.getStockFisico()) {
            throw new ReglaNegocioException("El conteo debe diferir del saldo y cubrir las reservas");
        }
        if (motivo == null || motivo.isBlank() || motivo.trim().length() > 250) {
            throw new ReglaNegocioException("Ingresa un motivo de hasta 250 caracteres");
        }
        var solicitud = new com.grupo05.negociar.model.entidades.movimiento.SolicitudAjuste();
        solicitud.setExistencia(existencia);
        solicitud.setSolicitante(solicitante);
        solicitud.setSaldoBase(existencia.getStockFisico());
        solicitud.setReservadoBase(existencia.getStockReservado());
        solicitud.setCantidadConteo(cantidadConteo);
        solicitud.setMotivo(motivo.trim());
        solicitud.setObservacion(observacion);
        var guardada = solicitudAjusteRepository.save(solicitud);
        negociarMetrics.registrarAjusteSolicitado();
        log.info("ajuste_solicitado idSolicitud={} idExistencia={} saldoBase={} cantidadConteo={} idSolicitante={}",
                guardada.getId(), idExistencia, guardada.getSaldoBase(), cantidadConteo, idSolicitante);
        return guardada;
    }

    @Override
    @Transactional
    public AjusteTecnico aprobar(Long idSolicitud, Long idAutorizante) {
        var solicitud = solicitudAjusteRepository.findByIdWithLock(idSolicitud)
                .orElseThrow(() -> new ReglaNegocioException("Solicitud de ajuste no encontrada"));
        if (!"PENDIENTE".equals(solicitud.getEstado())) {
            throw new ReglaNegocioException("La solicitud de ajuste ya fue resuelta");
        }
        if (solicitud.getSolicitante().getIdUsuario().equals(idAutorizante)) {
            throw new ReglaNegocioException("Otro administrador debe aprobar desde su propia sesión");
        }
        Usuario autorizante = usuarioRepository.findById(idAutorizante)
                .orElseThrow(() -> new ReglaNegocioException("Autorizante no encontrado"));
        validarAdministrador(autorizante);
        Existencia existencia = existenciaService.obtenerPorIdConBloqueo(solicitud.getExistencia().getIdExistencia());
        if (!solicitud.getSaldoBase().equals(existencia.getStockFisico())
                || !solicitud.getReservadoBase().equals(existencia.getStockReservado())) {
            throw new ReglaNegocioException("El saldo cambió desde el conteo; registra una nueva solicitud");
        }
        AjusteTecnico ajuste = registrarAjuste(existencia.getIdExistencia(), solicitud.getCantidadConteo(),
                solicitud.getMotivo(), solicitud.getObservacion(),
                solicitud.getSolicitante().getIdUsuario(), idAutorizante);
        solicitud.setAjuste(ajuste);
        solicitud.setEstado("APROBADA");
        solicitudAjusteRepository.save(solicitud);
        negociarMetrics.registrarAjusteAprobado();
        log.info("ajuste_aprobado idSolicitud={} idAjuste={} idExistencia={} idAutorizante={}",
                idSolicitud, ajuste.getIdAjuste(), existencia.getIdExistencia(), idAutorizante);
        return ajuste;
    }

    @Override
    public List<com.grupo05.negociar.model.entidades.movimiento.SolicitudAjuste> listarPendientes() {
        return solicitudAjusteRepository.findByEstadoOrderByFechaSolicitudAsc("PENDIENTE");
    }

    private void validarAdministrador(Usuario usuario) {
        if (!Boolean.TRUE.equals(usuario.getEstado()) || usuario.getRol() == null
                || !Boolean.TRUE.equals(usuario.getRol().getEstado())
                || !"ADMIN".equals(usuario.getRol().getNombre())) {
            throw new ReglaNegocioException("Se requiere un administrador activo");
        }
    }

    private AjusteTecnico registrarAjuste(Long idExistencia, long cantidadConteo, String motivo,
                                         String observacion, Long idUsuarioSolicitante, Long idUsuarioAutorizante) {
        if (cantidadConteo < 0) {
            throw new ReglaNegocioException("El conteo físico no puede ser un valor negativo");
        }
        if (motivo == null || motivo.trim().isEmpty()) {
            throw new ReglaNegocioException("El motivo del ajuste técnico es obligatorio");
        }
        if (motivo.trim().length() > 250) {
            throw new ReglaNegocioException("El motivo no debe exceder 250 caracteres");
        }
        if (idUsuarioSolicitante != null && idUsuarioSolicitante.equals(idUsuarioAutorizante)) {
            throw new ReglaNegocioException("El usuario autorizante debe ser distinto al usuario solicitante");
        }

        Usuario usuarioSolicitante = idUsuarioSolicitante != null
                ? usuarioRepository.findById(idUsuarioSolicitante)
                    .orElseThrow(() -> new ReglaNegocioException("Usuario solicitante no encontrado"))
                : null;
        if (usuarioSolicitante == null) {
            throw new ReglaNegocioException("No se pudo identificar al usuario solicitante");
        }

        Usuario usuarioAutorizante = usuarioRepository.findById(idUsuarioAutorizante)
                .orElseThrow(() -> new ReglaNegocioException("Usuario autorizante no encontrado"));
        if (!Boolean.TRUE.equals(usuarioAutorizante.getEstado())
                || usuarioAutorizante.getRol() == null
                || !"ADMIN".equals(usuarioAutorizante.getRol().getNombre())
                || !Boolean.TRUE.equals(usuarioAutorizante.getRol().getEstado())) {
            throw new ReglaNegocioException("Solo un administrador activo puede autorizar ajustes técnicos");
        }

        Existencia existencia = existenciaService.obtenerPorIdConBloqueo(idExistencia);
        long stockAnterior = existencia.getStockFisico();

        if (cantidadConteo < existencia.getStockReservado()) {
            throw new ReglaNegocioException("El nuevo conteo (" + cantidadConteo + ") no puede ser menor al stock reservado actual (" + existencia.getStockReservado() + ")");
        }

        long diferencia = cantidadConteo - stockAnterior;
        if (diferencia == 0) {
            throw new ReglaNegocioException("No existe diferencia entre el conteo ingresado y el stock actual (" + stockAnterior + ")");
        }

        // 1. Cabecera de movimiento tipo AJUSTE
        MovimientoInventario movimiento = new MovimientoInventario();
        movimiento.setTipoMovimiento(TipoMovimiento.AJUSTE);
        movimiento.setEstado(EstadoMovimiento.CONFIRMADO);
        movimiento.setFechaMovimiento(OffsetDateTime.now());
        movimiento.setDocumentoReferencia("AJUSTE-TEC-" + System.currentTimeMillis());
        movimiento.setObservacion(observacion);
        movimiento.setUsuario(usuarioAutorizante);

        MovimientoInventario movimientoGuardado = movimientoInventarioRepository.save(movimiento);

        // 2. Modificación de existencia con bloqueo
        existenciaService.modificarStockFisico(idExistencia, diferencia);

        // 3. Detalle de movimiento
        DetalleMovimiento detalle = new DetalleMovimiento();
        detalle.setMovimiento(movimientoGuardado);
        detalle.setExistencia(existencia);
        detalle.setOperacion(diferencia > 0 ? OperacionDetalle.SUMA : OperacionDetalle.RESTA);
        detalle.setCantidad(Math.abs(diferencia));
        detalleMovimientoRepository.save(detalle);

        // 4. Registro de Ajuste Técnico
        AjusteTecnico ajuste = new AjusteTecnico();
        ajuste.setMovimiento(movimientoGuardado);
        ajuste.setUsuario(usuarioAutorizante);
        ajuste.setMotivo(motivo.trim());
        ajuste.setCantidadAnterior(stockAnterior);
        ajuste.setCantidadNueva(cantidadConteo);
        ajuste.setFechaAjuste(OffsetDateTime.now());
        ajuste.setObservacion(observacion);

        return ajusteTecnicoRepository.save(ajuste);
    }

    @Override
    public AjusteTecnico obtenerPorId(Long id) {
        return ajusteTecnicoRepository.findById(id)
                .orElseThrow(() -> new ReglaNegocioException("Ajuste técnico no encontrado con ID: " + id));
    }

    @Override
    public List<AjusteTecnico> listarTodos() {
        return ajusteTecnicoRepository.findAll();
    }
}
