package co.biolearn.service.impl;

import co.biolearn.dto.*;
import co.biolearn.enums.EstadoPerfil;
import co.biolearn.enums.RolContador;
import co.biolearn.exception.RecursoNoEncontradoException;
import co.biolearn.exception.SinPermisoException;
import co.biolearn.exception.SolicitudInvalidaException;
import co.biolearn.model.*;
import co.biolearn.repository.*;
import co.biolearn.service.ArchivoFirma;
import co.biolearn.service.CorreoService;
import co.biolearn.service.PasarelaPago;
import co.biolearn.service.ReembolsoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static co.biolearn.service.impl.ReembolsoPresentacion.*;
import static co.biolearn.service.impl.ReembolsoReglas.*;
import static co.biolearn.service.impl.Textos.*;

/**
 * Módulo de Pagos, Fase 2: reembolsos con nota crédito.
 * - El estudiante pide el reembolso de uno o varios cursos de un pago aprobado: dentro de los 8 días siguientes al pago
 *   y con menos del 20 % de avance en cada curso. Una sola solicitud por vez para cada curso pagado.
 * - Mientras se revisa, el curso queda en pausa (inscripción en_reembolso) para que el avance no cambie.
 * - Devolución: tarjeta y Nequi vuelven al mismo medio por la pasarela al aprobar (queda devuelto). PSE y transferencia:
 *   el estudiante indica una cuenta bancaria o un Nequi; el contador hace la devolución y la registra (aprobado → devuelto).
 * - Aprobar (administrador financiero o auxiliar; el auditor solo consulta): los cursos quedan retirados y se emite una
 *   nota crédito BIO-NC-AAAA-000001 sobre la factura del pago, con una línea por curso. Si todos los cursos del pago
 *   quedan reembolsados, el pago pasa a reembolsado. Rechazar o cancelar devuelve los cursos a su estado anterior.
 * - Aprobación automática: si todos los cursos elegidos tienen 0 % de avance (y la solicitud está en plazo), se aprueba
 *   al solicitarla, sin pasar por el contador. Con tarjeta o Nequi el dinero se devuelve de inmediato; con PSE o
 *   transferencia queda «por devolver» y el contador registra la devolución. Con avance entre 0 y 20 % la revisa un contador.
 * - Los números de cuenta solo se muestran completos al contador que puede hacer la devolución.
 *
 * Este servicio coordina los pasos y consulta la base de datos. Las reglas de negocio están en {@link ReembolsoReglas},
 * cómo se presenta cada reembolso (respuestas, textos y correos) en {@link ReembolsoPresentacion} y las funciones de
 * texto comunes en {@link Textos}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReembolsoServiceImpl implements ReembolsoService {

    static final Set<String> VIGENTES = Set.of("solicitado", "aprobado", "devuelto");
    static final Set<String> ESTADOS = Set.of("solicitado", "aprobado", "devuelto", "rechazado", "cancelado");
    private static final Pattern ARCHIVO = Pattern.compile("^/api/archivos/([0-9a-f-]{36}\\.(pdf|png|jpg))(\\?.*)?$");

    private final ReembolsoRepository reembolsoRepository;
    private final ReembolsoInscripcionRepository reembolsoInscripcionRepository;
    private final NotaCreditoRepository notaCreditoRepository;
    private final ConsecutivoNotaCreditoRepository consecutivoRepository;
    private final PagoRepository pagoRepository;
    private final FacturaRepository facturaRepository;
    private final DatosFacturacionRepository datosFacturacionRepository;
    private final InscripcionRepository inscripcionRepository;
    private final NotificacionRepository notificacionRepository;
    private final PerfilEstudianteRepository perfilEstudianteRepository;
    private final PerfilContadorRepository perfilContadorRepository;
    private final InscripcionServiceImpl inscripcionService;
    private final PasarelaPago pasarela;
    private final ArchivoFirma archivoFirma;
    private final CorreoService correoService;

    // ── estudiante ──────────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public OpcionesReembolsoResponse opciones(Integer idPago, Usuario usuario) {
        Pago pago = pagoPropio(idPago, usuario);
        String motivoPago = motivoPagoNoReembolsable(pago);
        List<OpcionesReembolsoResponse.Curso> cursos = pago.getItems().stream().map(it -> {
            BigDecimal avance = inscripcionService.avance(it.getInscripcion());
            String motivo = motivoPago != null ? motivoPago : motivoCursoNoReembolsable(it, avance);
            Curso c = it.getInscripcion().getCurso();
            return OpcionesReembolsoResponse.Curso.builder().idInscripcion(it.getInscripcion().getId()).curso(c.getNombre())
                    .codigoCurso(c.getCodigo()).monto(it.getMontoAsignado()).avance(avance)
                    .estadoInscripcion(it.getInscripcion().getEstado()).reembolsable(motivo == null).motivo(motivo).build();
        }).toList();
        return OpcionesReembolsoResponse.builder().idPago(pago.getId()).medioNombre(PagoServiceImpl.NOMBRES_MEDIO.getOrDefault(pago.getMedioPago(), pago.getMedioPago()))
                .fechaPago(pago.getFechaPago()).plazoHasta(plazo(pago)).enPlazo(enPlazo(pago))
                .devolucionAlMismoMedio(AL_MISMO_MEDIO.contains(pago.getMedioPago()))
                .diasPlazo(DIAS_PLAZO).avanceMaximo(AVANCE_MAXIMO).cursos(cursos).build();
    }

    @Override
    @Transactional
    public ReembolsoResponse solicitar(SolicitudReembolsoRequest req, Usuario usuario) {
        Pago pago = pagoPropio(req.getIdPago(), usuario);
        if (new HashSet<>(req.getIdsInscripcion()).size() != req.getIdsInscripcion().size())
            throw new IllegalArgumentException("Hay cursos repetidos en la solicitud");
        Reembolso r = Reembolso.builder().pago(pago).solicitante(usuario).motivo(req.getMotivo().trim()).estado("solicitado").build();
        String motivoPago = motivoPagoNoReembolsable(pago);
        if (motivoPago != null) throw new SolicitudInvalidaException(motivoPago);
        datosDevolucion(r, pago, req);                                   // 400 si faltan datos de la cuenta o del Nequi

        BigDecimal total = BigDecimal.ZERO;
        for (Integer idInscripcion : req.getIdsInscripcion()) {
            PagoInscripcion linea = pago.getItems().stream().filter(x -> x.getInscripcion().getId().equals(idInscripcion)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("El curso indicado (inscripción " + idInscripcion + ") no pertenece a este pago"));
            Inscripcion insc = linea.getInscripcion();
            BigDecimal avance = inscripcionService.avance(insc);
            String motivo = motivoCursoNoReembolsable(linea, avance);
            if (motivo != null) throw new SolicitudInvalidaException("«" + insc.getCurso().getNombre() + "»: " + motivo);
            r.getItems().add(ReembolsoInscripcion.builder().reembolso(r).pagoInscripcion(linea).monto(linea.getMontoAsignado())
                    .avance(avance).estadoInscripcionPrevio(insc.getEstado()).build());
            total = total.add(linea.getMontoAsignado());
        }
        r.setMonto(total);
        reembolsoRepository.save(r);
        if (aprobableAutomaticamente(r)) {                              // casos simples: sin avance y dentro del plazo
            r.setAprobacionAutomatica(true);
            aprobarSolicitud(r, null);
            return aReembolso(r, Vista.ESTUDIANTE);
        }
        r.getItems().forEach(it -> {                                    // el curso queda en pausa mientras se revisa
            Inscripcion insc = it.getPagoInscripcion().getInscripcion();
            if ("activa".equals(insc.getEstado())) { insc.setEstado("en_reembolso"); inscripcionRepository.save(insc); }
        });
        notificar(r, "Solicitud de reembolso recibida", "Recibimos tu solicitud de reembolso por " + PagoPresentacion.pesos(total)
                + ". Mientras la revisamos, " + (r.getItems().size() == 1 ? "el curso queda en pausa." : "los cursos quedan en pausa."), null);
        return aReembolso(r, Vista.ESTUDIANTE);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReembolsoResponse> misReembolsos(Usuario usuario) {
        perfilEstudiante(usuario);
        return reembolsoRepository.findBySolicitante_IdOrderBySolicitadoEnDesc(usuario.getId()).stream()
                .map(r -> aReembolso(r, Vista.ESTUDIANTE)).toList();
    }

    @Override
    @Transactional
    public ReembolsoResponse cancelar(Integer idReembolso, Usuario usuario) {
        Reembolso r = buscar(idReembolso);
        PerfilEstudiante est = perfilEstudiante(usuario);
        if (!r.getPago().getEstudiante().getId().equals(est.getId())) throw new SinPermisoException("Esta solicitud de reembolso no es tuya");
        exigirSolicitado(r);
        r.setEstado("cancelado");
        r.setResueltoEn(LocalDateTime.now());
        reembolsoRepository.save(r);
        restaurarCursos(r);
        return aReembolso(r, Vista.ESTUDIANTE);
    }

    @Override
    @Transactional(readOnly = true)
    public NotaCreditoResponse miNotaCredito(Integer idNota, Usuario usuario) {
        PerfilEstudiante est = perfilEstudiante(usuario);
        NotaCredito n = buscarNota(idNota);
        if (!n.getEstudiante().getId().equals(est.getId())) throw new SinPermisoException("Esta nota crédito no es tuya");
        return aNota(n);
    }

    // ── contador ────────────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<ReembolsoResponse> reembolsos(String estado, String busqueda, LocalDate desde, LocalDate hasta, Usuario usuario) {
        Vista vista = vistaContador(usuario);
        if (estado != null && !estado.isBlank() && !ESTADOS.contains(estado))
            throw new IllegalArgumentException("Estado no válido. Usa: solicitado, aprobado, devuelto, rechazado o cancelado");
        if (desde != null && hasta != null && desde.isAfter(hasta)) throw new IllegalArgumentException("La fecha inicial no puede ser posterior a la final");
        String q = normalizar(busqueda);
        return reembolsoRepository.findAllByOrderBySolicitadoEnDesc().stream()
                .filter(r -> estado == null || estado.isBlank() || estado.equals(r.getEstado()))
                .filter(r -> enRango(r.getSolicitadoEn(), desde, hasta))
                .filter(r -> q.isEmpty() || normalizar(textoBusqueda(r)).contains(q))
                .map(r -> aReembolso(r, vista)).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ReembolsoResponse reembolso(Integer idReembolso, Usuario usuario) {
        return aReembolso(buscar(idReembolso), vistaContador(usuario));
    }

    @Override
    @Transactional
    public ReembolsoResponse aprobar(Integer idReembolso, Usuario usuario) {
        PerfilContador contador = contadorQueResuelve(usuario);
        Reembolso r = buscar(idReembolso);
        exigirSolicitado(r);
        aprobarSolicitud(r, contador);
        return aReembolso(r, Vista.COMPLETA);
    }

    /** Aprueba (contador = null: aprobación automática), devuelve por la pasarela si aplica, emite la nota crédito y avisa. */
    private void aprobarSolicitud(Reembolso r, PerfilContador contador) {
        Pago pago = r.getPago();
        Factura factura = facturaRepository.findByPago_Id(pago.getId())
                .orElseThrow(() -> new SolicitudInvalidaException("El pago no tiene factura; no se puede emitir la nota crédito"));
        r.setEstado("aprobado");
        r.setContador(contador);
        r.setResueltoEn(LocalDateTime.now());
        r.getItems().forEach(it -> {                                    // los cursos reembolsados quedan retirados (se conserva el progreso)
            Inscripcion insc = it.getPagoInscripcion().getInscripcion();
            insc.setEstado("retirada");
            inscripcionRepository.save(insc);
        });
        if ("mismo_medio".equals(r.getMedioDevolucion())) {             // tarjeta o Nequi: la pasarela devuelve al mismo medio
            r.setReferenciaDevolucion(pasarela.reembolsar(pago, r.getMonto()));
            r.setDevueltoEn(LocalDateTime.now());
            r.setEstado("devuelto");
        }
        reembolsoRepository.save(r);
        actualizarEstadoPago(pago);
        NotaCredito nota = emitirNota(r, factura);
        enviarNota(nota);
        notificar(r, contador == null ? "Reembolso aprobado automáticamente" : "Reembolso aprobado",
                "Tu reembolso de " + PagoPresentacion.pesos(r.getMonto()) + " fue aprobado" + (contador == null ? " automáticamente porque no tenías avance en " + (r.getItems().size() == 1 ? "el curso" : "los cursos") : "")
                + " (nota crédito " + nota.getNumero() + "). "
                + ("devuelto".equals(r.getEstado()) ? "El dinero se devolvió a tu " + medioPagoNombre(pago) + "." : "Te devolveremos el dinero " + aDestino(r) + "."), contador);
    }

    @Override
    @Transactional
    public ReembolsoResponse rechazar(Integer idReembolso, RechazoPagoRequest req, Usuario usuario) {
        PerfilContador contador = contadorQueResuelve(usuario);
        Reembolso r = buscar(idReembolso);
        exigirSolicitado(r);
        String motivo = req.getMotivo().trim();
        r.setEstado("rechazado");
        r.setJustificacion(motivo);
        r.setContador(contador);
        r.setResueltoEn(LocalDateTime.now());
        reembolsoRepository.save(r);
        restaurarCursos(r);
        notificar(r, "Reembolso rechazado", "Tu solicitud de reembolso fue rechazada: " + motivo + ". Ya puedes continuar con tus cursos.", contador);
        Usuario u = r.getPago().getEstudiante().getUsuario();
        correoService.avisoReembolso(u.getCorreo(), u.getNombre(), "Solicitud de reembolso rechazada",
                "Revisamos tu solicitud de reembolso por <strong>" + PagoPresentacion.pesos(r.getMonto()) + "</strong> y no fue aprobada.<br>Motivo: "
                        + HtmlUtils.htmlEscape(motivo) + "<br>Tus cursos siguen disponibles.");
        return aReembolso(r, Vista.COMPLETA);
    }

    @Override
    @Transactional
    public ReembolsoResponse registrarDevolucion(Integer idReembolso, DevolucionRequest req, Usuario usuario) {
        PerfilContador contador = contadorQueResuelve(usuario);
        Reembolso r = buscar(idReembolso);
        if (!"aprobado".equals(r.getEstado()))
            throw new SolicitudInvalidaException("Solo se registra la devolución de un reembolso aprobado (estado " + r.getEstado() + ")");
        if ("mismo_medio".equals(r.getMedioDevolucion()))
            throw new SolicitudInvalidaException("Este reembolso lo devuelve la pasarela al mismo medio de pago");
        if (req.getComprobanteUrl() != null && !req.getComprobanteUrl().isBlank()) {
            Matcher m = ARCHIVO.matcher(req.getComprobanteUrl().trim());
            if (!m.matches()) throw new IllegalArgumentException("El comprobante debe ser un archivo subido a la plataforma (PDF, PNG o JPG)");
            r.setComprobanteDevolucionUrl("/api/archivos/" + m.group(1));
        }
        r.setReferenciaDevolucion(req.getReferencia().trim());
        r.setDevueltoEn(LocalDateTime.now());
        r.setEstado("devuelto");
        if (r.getContador() == null) r.setContador(contador);
        reembolsoRepository.save(r);
        String destino = aDestino(r);
        notificar(r, "Dinero devuelto", "Te devolvimos " + PagoPresentacion.pesos(r.getMonto()) + " " + destino + ". Referencia " + r.getReferenciaDevolucion() + ".", contador);
        Usuario u = r.getPago().getEstudiante().getUsuario();
        correoService.avisoReembolso(u.getCorreo(), u.getNombre(), "Te devolvimos tu dinero",
                "Te devolvimos <strong>" + PagoPresentacion.pesos(r.getMonto()) + "</strong> " + HtmlUtils.htmlEscape(destino)
                        + ".<br>Referencia de la transacción: " + HtmlUtils.htmlEscape(r.getReferenciaDevolucion()) + ".");
        return aReembolso(r, Vista.COMPLETA);
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotaCreditoResponse> notasCredito(String busqueda, LocalDate desde, LocalDate hasta) {
        if (desde != null && hasta != null && desde.isAfter(hasta)) throw new IllegalArgumentException("La fecha inicial no puede ser posterior a la final");
        String q = normalizar(busqueda);
        return notaCreditoRepository.findAllByOrderByFechaEmisionDesc().stream()
                .filter(n -> enRango(n.getFechaEmision(), desde, hasta))
                .filter(n -> q.isEmpty() || normalizar(n.getNumero() + " " + n.getFactura().getNumero() + " " + textoBusqueda(n.getReembolso())).contains(q))
                .map(this::aNota).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public NotaCreditoResponse notaCredito(Integer idNota) { return aNota(buscarNota(idNota)); }

    @Override
    @Transactional
    public NotaCreditoResponse enviarNotaCredito(Integer idNota, Usuario usuario) {
        contadorQueResuelve(usuario);
        NotaCredito n = buscarNota(idNota);
        enviarNota(n);
        return aNota(n);
    }

    // ── apoyo del servicio ──────────────────────────────────────────────────

    /** null si el curso se puede reembolsar; si no, el motivo. */
    private String motivoCursoNoReembolsable(PagoInscripcion linea, BigDecimal avance) {
        if (reembolsoInscripcionRepository.existsByPagoInscripcion_IdAndReembolso_EstadoIn(linea.getId(), List.of("solicitado")))
            return "Ya tiene una solicitud de reembolso en trámite";
        if (reembolsoInscripcionRepository.existsByPagoInscripcion_IdAndReembolso_EstadoIn(linea.getId(), List.of("aprobado", "devuelto")))
            return "Ya fue reembolsado";
        String estado = linea.getInscripcion().getEstado();
        if ("completada".equals(estado)) return "Ya completaste este curso";
        if ("suspendida".equals(estado)) return "Tu inscripción está suspendida";
        if (!"activa".equals(estado) && !"retirada".equals(estado)) return "La inscripción no está activa";
        if (avance != null && avance.compareTo(AVANCE_MAXIMO) >= 0)
            return "Llevas un avance del " + avance.stripTrailingZeros().toPlainString() + " %; solo se reembolsa con menos del " + AVANCE_MAXIMO + " %";
        return null;
    }

    /** El pago queda reembolsado cuando todos sus cursos tienen un reembolso aprobado o devuelto. */
    private void actualizarEstadoPago(Pago pago) {
        boolean todos = pago.getItems().stream().allMatch(it ->
                reembolsoInscripcionRepository.existsByPagoInscripcion_IdAndReembolso_EstadoIn(it.getId(), List.of("aprobado", "devuelto")));
        if (todos) { pago.setEstado("reembolsado"); pagoRepository.save(pago); }
    }

    /** Rechazada o cancelada: los cursos en pausa vuelven al estado que tenían al solicitar. */
    private void restaurarCursos(Reembolso r) {
        r.getItems().forEach(it -> {
            Inscripcion insc = it.getPagoInscripcion().getInscripcion();
            if ("en_reembolso".equals(insc.getEstado())) {
                insc.setEstado(it.getEstadoInscripcionPrevio());
                inscripcionRepository.save(insc);
            }
        });
    }

    /** Nota crédito BIO-NC-AAAA-000001; la fila del consecutivo se bloquea para no repetir números. */
    NotaCredito emitirNota(Reembolso r, Factura factura) {
        int anio = LocalDate.now().getYear();
        ConsecutivoNotaCredito c = consecutivoRepository.bloquear(anio).orElseGet(() -> ConsecutivoNotaCredito.builder().anio(anio).ultimo(0).build());
        c.setUltimo(c.getUltimo() + 1);
        consecutivoRepository.save(c);
        DatosFacturacion datos = datosFacturacionRepository.findFirstByOrderByActualizadoEnDescIdDesc().orElse(null);
        NotaCredito n = NotaCredito.builder().reembolso(r).factura(factura).estudiante(r.getPago().getEstudiante()).datosFacturacion(datos)
                .numero(String.format("BIO-NC-%d-%06d", anio, c.getUltimo())).motivo(r.getMotivo()).montoTotal(r.getMonto()).build();
        return notaCreditoRepository.save(n);
    }

    private void enviarNota(NotaCredito n) {
        Reembolso r = n.getReembolso();
        Usuario u = n.getEstudiante().getUsuario();
        correoService.notaCredito(u.getCorreo(), u.getNombre(), n.getNumero(), n.getFactura().getNumero(), filasCorreo(r), PagoPresentacion.pesos(n.getMontoTotal()), pieCorreo(n));
        log.info("Nota crédito {} enviada por correo a {} ({})", n.getNumero(), u.getCorreo(), PagoPresentacion.pesos(n.getMontoTotal()));
        n.setEnviadaPorCorreo(true);
        n.setEnviadaEn(LocalDateTime.now());
        notaCreditoRepository.save(n);
    }

    private void notificar(Reembolso r, String titulo, String contenido, PerfilContador contador) {
        notificacionRepository.save(Notificacion.builder().usuario(r.getPago().getEstudiante().getUsuario())
                .emisor(contador != null ? contador.getUsuario() : null)
                .tipo("reembolso").entidadId(r.getId()).titulo(titulo).contenido(contenido).build());
    }

    /** Contador activo que puede resolver: administrador financiero o auxiliar (el auditor solo consulta). */
    private PerfilContador contadorQueResuelve(Usuario usuario) {
        PerfilContador c = perfilContador(usuario);
        if (c.getEstado() != EstadoPerfil.activo) throw new SinPermisoException("Tu perfil de contador no está activo");
        if (c.getRolContador() == RolContador.auditor) throw new SinPermisoException("El rol auditor solo consulta los reembolsos");
        return c;
    }

    /** Quien puede hacer la devolución ve la cuenta completa; el auditor (o un perfil inactivo) la ve enmascarada. */
    private Vista vistaContador(Usuario usuario) {
        PerfilContador c = perfilContador(usuario);
        return c.getEstado() == EstadoPerfil.activo && c.getRolContador() != RolContador.auditor ? Vista.COMPLETA : Vista.ENMASCARADA;
    }

    private PerfilContador perfilContador(Usuario usuario) {
        return perfilContadorRepository.findByUsuario_Id(usuario.getId())
                .orElseThrow(() -> new SinPermisoException("Esta función es exclusiva de los contadores"));
    }

    private Pago pagoPropio(Integer idPago, Usuario usuario) {
        PerfilEstudiante est = perfilEstudiante(usuario);
        Pago p = pagoRepository.findById(idPago).orElseThrow(() -> new RecursoNoEncontradoException("El pago indicado no existe"));
        if (!p.getEstudiante().getId().equals(est.getId())) throw new SinPermisoException("Este pago no es tuyo");
        return p;
    }

    private PerfilEstudiante perfilEstudiante(Usuario usuario) {
        return perfilEstudianteRepository.findByUsuario_Id(usuario.getId())
                .orElseThrow(() -> new SinPermisoException("Esta función es exclusiva de los estudiantes"));
    }

    private Reembolso buscar(Integer id) {
        return reembolsoRepository.findById(id).orElseThrow(() -> new RecursoNoEncontradoException("La solicitud de reembolso indicada no existe"));
    }

    private NotaCredito buscarNota(Integer id) {
        return notaCreditoRepository.findById(id).orElseThrow(() -> new RecursoNoEncontradoException("La nota crédito indicada no existe"));
    }

    ReembolsoResponse aReembolso(Reembolso r, Vista vista) {
        Optional<NotaCredito> n = r.getId() == null ? Optional.empty() : notaCreditoRepository.findByReembolso_Id(r.getId());
        return ReembolsoPresentacion.reembolso(r, vista, facturaRepository.findByPago_Id(r.getPago().getId()), n, archivoFirma.firmar(r.getComprobanteDevolucionUrl()));
    }

    private NotaCreditoResponse aNota(NotaCredito n) { return ReembolsoPresentacion.notaCredito(n); }
}
