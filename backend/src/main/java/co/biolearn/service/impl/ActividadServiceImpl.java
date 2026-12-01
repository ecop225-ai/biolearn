package co.biolearn.service.impl;

import co.biolearn.dto.*;
import co.biolearn.enums.RolUsuario;
import co.biolearn.exception.RecursoNoEncontradoException;
import co.biolearn.exception.SinPermisoException;
import co.biolearn.exception.SolicitudInvalidaException;
import co.biolearn.model.*;
import co.biolearn.repository.*;
import co.biolearn.service.ActividadService;
import co.biolearn.service.ArchivoFirma;
import co.biolearn.service.ContenidoHtmlSanitizer;
import co.biolearn.service.CorreoService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Actividades (migración 012).
 * Docente: titular y colaboradores crean, editan, amplían plazos, dan prórrogas y califican; los invitados y el
 * Administrador solo consultan. La fecha límite general no se edita libremente una vez que la actividad está
 * disponible: se amplía con un motivo que queda en el historial y se avisa a los estudiantes.
 * Estudiante: ve las actividades de las lecciones activas de sus cursos con acceso; entrega mientras su
 * inscripción esté activa (no en repaso), la actividad esté activa y no haya pasado su fecha límite (la de su
 * prórroga si la tiene), salvo que la actividad acepte entregas tardías. Puede volver a entregar mientras la
 * entrega no esté calificada o si el docente la devolvió para corregir.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ActividadServiceImpl implements ActividadService {

    static final Set<String> TIPOS = Set.of("tarea", "proyecto", "investigacion", "ejercicio", "otro");
    static final Set<String> ESTADOS = Set.of("activa", "inactiva", "cerrada");
    static final Set<String> VISIBLES_ESTUDIANTE = Set.of("activa", "cerrada");
    static final Set<String> RESULTADOS = Set.of("aprobada", "devuelta", "rechazada");
    static final DateTimeFormatter FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final ActividadRepository actividadRepository;
    private final EntregaActividadRepository entregaRepository;
    private final ProrrogaActividadRepository prorrogaRepository;
    private final CambioPlazoActividadRepository cambioPlazoRepository;
    private final LeccionRepository leccionRepository;
    private final InscripcionRepository inscripcionRepository;
    private final PerfilDocenteRepository perfilDocenteRepository;
    private final PerfilEstudianteRepository perfilEstudianteRepository;
    private final NotificacionRepository notificacionRepository;
    private final ContenidoCursoServiceImpl contenidoService;   // rolEnCurso: titular, colaborador o invitado
    private final CorreoService correoService;
    private final ArchivoFirma archivoFirma;

    // ════════════════════════════════════════════════════════════════ docente

    @Override
    public List<ActividadResponse> listarPorLeccion(Integer idLeccion, Usuario usuario) {
        Leccion l = buscarLeccion(idLeccion);
        exigirLectura(l.getCurso(), usuario);
        return actividadRepository.findByLeccion_IdOrderByFechaLimiteAscIdAsc(idLeccion).stream()
                .map(a -> aDocente(a, false)).toList();
    }

    @Override
    public ActividadResponse detalle(Integer idActividad, Usuario usuario) {
        Actividad a = buscarActividad(idActividad);
        exigirLectura(curso(a), usuario);
        return aDocente(a, true);
    }

    @Override
    @Transactional
    public ActividadResponse crear(Integer idLeccion, ActividadRequest r, Usuario usuario) {
        Leccion l = buscarLeccion(idLeccion);
        exigirEdicion(l.getCurso(), usuario);
        if ("archivada".equals(l.getEstado())) throw new SolicitudInvalidaException("La lección está archivada; restáurala para agregarle actividades");
        if (vacio(r.getNombre())) throw new IllegalArgumentException("El nombre de la actividad es obligatorio");
        if (r.getFechaLimite() == null) throw new IllegalArgumentException("La fecha límite es obligatoria");
        if (!r.getFechaLimite().isAfter(LocalDateTime.now())) throw new IllegalArgumentException("La fecha límite debe ser posterior a hoy");
        validarFechaDisponible(r.getFechaDisponible(), r.getFechaLimite());
        Actividad a = Actividad.builder()
                .leccion(l).docente(perfilDocente(usuario))
                .nombre(r.getNombre().trim())
                .descripcion(textoONull(r.getDescripcion()))
                .instrucciones(ContenidoHtmlSanitizer.limpiar(r.getInstrucciones()))
                .tipo(r.getTipo() == null ? "tarea" : validar(r.getTipo(), TIPOS, "El tipo debe ser tarea, proyecto, investigacion, ejercicio u otro"))
                .fechaDisponible(r.getFechaDisponible())
                .fechaLimite(r.getFechaLimite())
                .permiteEntregaTardia(Boolean.TRUE.equals(r.getPermiteEntregaTardia()))
                .puntajeMaximo(r.getPuntajeMaximo() == null ? BigDecimal.TEN : r.getPuntajeMaximo())
                .estado("activa")
                .build();
        aplicarArchivoReferencia(a, r);
        return aDocente(actividadRepository.save(a), true);
    }

    @Override
    @Transactional
    public ActividadResponse actualizar(Integer idActividad, ActividadRequest r, Usuario usuario) {
        Actividad a = buscarActividad(idActividad);
        exigirEdicion(curso(a), usuario);
        if (r.getNombre() != null) {
            if (r.getNombre().isBlank()) throw new IllegalArgumentException("El nombre de la actividad no puede quedar vacío");
            a.setNombre(r.getNombre().trim());
        }
        if (r.getDescripcion() != null) a.setDescripcion(textoONull(r.getDescripcion()));
        if (r.getInstrucciones() != null) a.setInstrucciones(ContenidoHtmlSanitizer.limpiar(r.getInstrucciones()));
        if (r.getTipo() != null) a.setTipo(validar(r.getTipo(), TIPOS, "El tipo debe ser tarea, proyecto, investigacion, ejercicio u otro"));
        if (r.getPermiteEntregaTardia() != null) a.setPermiteEntregaTardia(r.getPermiteEntregaTardia());
        if (r.getPuntajeMaximo() != null && r.getPuntajeMaximo().compareTo(a.getPuntajeMaximo()) != 0) {
            if (entregaRepository.findByActividad_IdOrderByFechaEntregaAsc(a.getId()).stream()
                    .anyMatch(e -> e.getCalificacion() != null && e.getCalificacion().compareTo(r.getPuntajeMaximo()) > 0)) {
                throw new SolicitudInvalidaException("Ya hay entregas calificadas con una nota mayor que " + r.getPuntajeMaximo().stripTrailingZeros().toPlainString());
            }
            a.setPuntajeMaximo(r.getPuntajeMaximo());
        }
        boolean yaDisponible = a.getFechaDisponible() == null || !a.getFechaDisponible().isAfter(LocalDateTime.now());
        if (r.getFechaLimite() != null && !r.getFechaLimite().equals(a.getFechaLimite())) {
            if (yaDisponible) {
                throw new SolicitudInvalidaException("Los estudiantes ya ven esta actividad: cambia la fecha límite con «Ampliar plazo» (queda el motivo y se les avisa) o da una prórroga a un estudiante");
            }
            if (!r.getFechaLimite().isAfter(LocalDateTime.now())) throw new IllegalArgumentException("La fecha límite debe ser posterior a hoy");
            a.setFechaLimite(r.getFechaLimite());
        }
        if (r.getFechaDisponible() != null && !r.getFechaDisponible().equals(a.getFechaDisponible())) {
            validarFechaDisponible(r.getFechaDisponible(), a.getFechaLimite());
            a.setFechaDisponible(r.getFechaDisponible());
        }
        aplicarArchivoReferencia(a, r);
        return aDocente(actividadRepository.save(a), true);
    }

    @Override
    @Transactional
    public ActividadResponse cambiarEstado(Integer idActividad, String estado, Usuario usuario) {
        Actividad a = buscarActividad(idActividad);
        exigirEdicion(curso(a), usuario);
        a.setEstado(validar(estado, ESTADOS, "El estado debe ser activa, inactiva o cerrada"));
        return aDocente(actividadRepository.save(a), true);
    }

    @Override
    @Transactional
    public ActividadResponse ampliarPlazo(Integer idActividad, PlazoActividadRequest r, Usuario usuario) {
        Actividad a = buscarActividad(idActividad);
        exigirEdicion(curso(a), usuario);
        if ("inactiva".equals(a.getEstado())) throw new SolicitudInvalidaException("La actividad está inactiva; actívala antes de cambiar su plazo");
        LocalDateTime anterior = a.getFechaLimite();
        if (anterior != null && !r.getFechaLimite().isAfter(anterior)) {
            throw new SolicitudInvalidaException("La nueva fecha límite debe ser posterior a la actual (" + anterior.format(FECHA_HORA) + ")");
        }
        PerfilDocente docente = perfilDocente(usuario);
        cambioPlazoRepository.save(CambioPlazoActividad.builder().actividad(a).docente(docente)
                .fechaAnterior(anterior).fechaNueva(r.getFechaLimite()).motivo(r.getMotivo().trim()).build());
        a.setFechaLimite(r.getFechaLimite());
        if ("cerrada".equals(a.getEstado())) a.setEstado("activa");   // ampliar el plazo vuelve a abrir las entregas
        actividadRepository.save(a);

        String titulo = "Nuevo plazo para «" + a.getNombre() + "»";
        String mensaje = "Tu docente amplió el plazo de la actividad «" + a.getNombre() + "» del curso «" + curso(a).getNombre()
                + "» hasta el " + r.getFechaLimite().format(FECHA_HORA) + ". Motivo: " + r.getMotivo().trim();
        estudiantesConAcceso(curso(a)).stream()
                .filter(i -> "activa".equals(InscripcionServiceImpl.estadoVigente(i, LocalDateTime.now())))
                .forEach(i -> avisar(i.getEstudiante().getUsuario(), usuario, a, titulo, mensaje));
        return aDocente(a, true);
    }

    @Override
    @Transactional
    public ActividadResponse otorgarProrroga(Integer idActividad, ProrrogaActividadRequest r, Usuario usuario) {
        Actividad a = buscarActividad(idActividad);
        exigirEdicion(curso(a), usuario);
        if ("inactiva".equals(a.getEstado())) throw new SolicitudInvalidaException("La actividad está inactiva; actívala antes de dar prórrogas");
        Inscripcion insc = inscripcionRepository.findByCurso_IdAndEstudiante_Id(curso(a).getId(), r.getIdEstudiante())
                .filter(i -> "activa".equals(InscripcionServiceImpl.estadoVigente(i, LocalDateTime.now())))
                .orElseThrow(() -> new SolicitudInvalidaException("El estudiante no tiene una inscripción activa en este curso"));
        if (a.getFechaLimite() != null && !r.getFechaLimite().isAfter(a.getFechaLimite())) {
            throw new SolicitudInvalidaException("La prórroga debe terminar después de la fecha límite general (" + a.getFechaLimite().format(FECHA_HORA) + ")");
        }
        entregaRepository.findByActividad_IdAndEstudiante_Id(a.getId(), r.getIdEstudiante())
                .filter(e -> "revisada".equals(e.getEstado()) || "rechazada".equals(e.getEstado()))
                .ifPresent(e -> { throw new SolicitudInvalidaException("La entrega de este estudiante ya está calificada; si debe corregirla, devuélvela al calificar"); });
        ProrrogaActividad p = prorrogaRepository.findByActividad_IdAndEstudiante_Id(a.getId(), r.getIdEstudiante())
                .orElseGet(() -> ProrrogaActividad.builder().actividad(a).estudiante(insc.getEstudiante()).build());
        p.setDocente(perfilDocente(usuario));
        p.setFechaLimite(r.getFechaLimite());
        p.setMotivo(r.getMotivo().trim());
        prorrogaRepository.save(p);
        avisar(insc.getEstudiante().getUsuario(), usuario, a, "Tienes prórroga en «" + a.getNombre() + "»",
                "Tu docente te dio plazo hasta el " + r.getFechaLimite().format(FECHA_HORA) + " para entregar la actividad «" + a.getNombre()
                        + "» del curso «" + curso(a).getNombre() + "». Motivo: " + r.getMotivo().trim());
        return aDocente(a, true);
    }

    @Override
    @Transactional
    public ActividadResponse quitarProrroga(Integer idActividad, Integer idEstudiante, Usuario usuario) {
        Actividad a = buscarActividad(idActividad);
        exigirEdicion(curso(a), usuario);
        ProrrogaActividad p = prorrogaRepository.findByActividad_IdAndEstudiante_Id(idActividad, idEstudiante)
                .orElseThrow(() -> new RecursoNoEncontradoException("Ese estudiante no tiene prórroga en esta actividad"));
        prorrogaRepository.delete(p);
        avisar(p.getEstudiante().getUsuario(), usuario, a, "Se retiró tu prórroga en «" + a.getNombre() + "»",
                "La actividad «" + a.getNombre() + "» vuelve a tener la fecha límite del curso"
                        + (a.getFechaLimite() != null ? ": " + a.getFechaLimite().format(FECHA_HORA) : "") + ".");
        return aDocente(a, true);
    }

    @Override
    @Transactional
    public ActividadResponse calificar(Integer idEntrega, CalificarEntregaRequest r, Usuario usuario) {
        EntregaActividad e = entregaRepository.findById(idEntrega)
                .orElseThrow(() -> new RecursoNoEncontradoException("La entrega indicada no existe"));
        Actividad a = e.getActividad();
        exigirEdicion(curso(a), usuario);
        String resultado = validar(r.getResultado(), RESULTADOS, "El resultado debe ser aprobada, devuelta o rechazada");
        if (r.getCalificacion() == null && !"devuelta".equals(resultado)) throw new IllegalArgumentException("Escribe la nota de la entrega");
        if (r.getCalificacion() != null && r.getCalificacion().compareTo(a.getPuntajeMaximo()) > 0) {
            throw new IllegalArgumentException("La nota no puede superar el puntaje máximo (" + a.getPuntajeMaximo().stripTrailingZeros().toPlainString() + ")");
        }
        e.setEstado(switch (resultado) { case "aprobada" -> "revisada"; case "devuelta" -> "devuelta"; default -> "rechazada"; });
        e.setCalificacion(r.getCalificacion());
        e.setComentarioRevisor(r.getComentario().trim());
        e.setSugerencias(textoONull(r.getSugerencias()));
        e.setRevisor(perfilDocente(usuario));
        e.setFechaRevision(LocalDateTime.now());
        entregaRepository.save(e);

        String nota = r.getCalificacion() == null ? "" : " Nota: " + r.getCalificacion().stripTrailingZeros().toPlainString()
                + " de " + a.getPuntajeMaximo().stripTrailingZeros().toPlainString() + ".";
        String titulo = switch (resultado) {
            case "devuelta" -> "Corrige tu entrega de «" + a.getNombre() + "»";
            case "rechazada" -> "Tu entrega de «" + a.getNombre() + "» fue rechazada";
            default -> "Ya calificaron «" + a.getNombre() + "»";
        };
        String mensaje = switch (resultado) {
            case "devuelta" -> "Tu docente revisó tu entrega de «" + a.getNombre() + "» y te pide corregirla y volver a entregarla." + nota;
            case "rechazada" -> "Tu docente rechazó tu entrega de «" + a.getNombre() + "»." + nota;
            default -> "Tu docente calificó tu entrega de «" + a.getNombre() + "»." + nota;
        } + " Revisa la retroalimentación en «Actividades».";
        avisar(e.getEstudiante().getUsuario(), usuario, a, titulo, mensaje);
        return aDocente(a, true);
    }

    // ════════════════════════════════════════════════════════════════ estudiante

    @Override
    public List<ActividadResponse> misActividades(Usuario usuario) {
        PerfilEstudiante est = perfilEstudiante(usuario);
        LocalDateTime ahora = LocalDateTime.now();
        List<ActividadResponse> todas = new ArrayList<>();
        inscripcionRepository.findByEstudiante_IdOrderByFechaInscripcionDesc(est.getId()).stream()
                .filter(i -> InscripcionServiceImpl.CON_ACCESO.contains(InscripcionServiceImpl.estadoVigente(i, ahora)))
                .forEach(i -> todas.addAll(paraEstudiante(i, est, ahora)));
        todas.sort(Comparator.comparing(ActividadResponse::getMiFechaLimite, Comparator.nullsLast(Comparator.naturalOrder())));
        return todas;
    }

    @Override
    public List<ActividadResponse> actividadesDelCurso(Integer idCurso, Usuario usuario) {
        PerfilEstudiante est = perfilEstudiante(usuario);
        LocalDateTime ahora = LocalDateTime.now();
        Inscripcion insc = inscripcionRepository.findByCurso_IdAndEstudiante_Id(idCurso, est.getId())
                .orElseThrow(() -> new SinPermisoException("No estás inscrito en este curso"));
        if (!InscripcionServiceImpl.CON_ACCESO.contains(InscripcionServiceImpl.estadoVigente(insc, ahora))) {
            throw new SinPermisoException("No tienes acceso a este curso en este momento; revisa su estado en «Mis cursos»");
        }
        return paraEstudiante(insc, est, ahora);
    }

    @Override
    @Transactional
    public ActividadResponse entregar(Integer idActividad, EntregaActividadRequest r, Usuario usuario) {
        PerfilEstudiante est = perfilEstudiante(usuario);
        Actividad a = buscarActividad(idActividad);
        if (!VISIBLES_ESTUDIANTE.contains(a.getEstado()) || !"activa".equals(a.getLeccion().getEstado())) {
            throw new RecursoNoEncontradoException("La actividad no está disponible");
        }
        LocalDateTime ahora = LocalDateTime.now();
        Inscripcion insc = inscripcionRepository.findByCurso_IdAndEstudiante_Id(curso(a).getId(), est.getId())
                .orElseThrow(() -> new SinPermisoException("No estás inscrito en este curso"));
        Optional<ProrrogaActividad> prorroga = prorrogaRepository.findByActividad_IdAndEstudiante_Id(a.getId(), est.getId());
        Optional<EntregaActividad> previa = entregaRepository.findByActividad_IdAndEstudiante_Id(a.getId(), est.getId());
        String motivo = motivoNoEntrega(a, insc, prorroga.orElse(null), previa.orElse(null), ahora);
        if (motivo != null) {
            if (!InscripcionServiceImpl.CON_ACCESO.contains(InscripcionServiceImpl.estadoVigente(insc, ahora))) throw new SinPermisoException(motivo);
            throw new SolicitudInvalidaException(motivo);
        }
        LocalDateTime limite = fechaLimiteDe(a, prorroga.orElse(null));
        String url = sinFirma(r.getArchivoUrl());
        EntregaActividad e = previa.orElseGet(() -> EntregaActividad.builder().actividad(a).estudiante(est).build());
        e.setUrlArchivo(url);
        e.setNombreArchivo(r.getNombreArchivo().trim());
        e.setTipoArchivo(url.endsWith(".pdf") ? "documento" : "imagen");
        e.setTamanioKb(r.getTamanioKb());
        e.setComentarioEstudiante(textoONull(r.getComentario()));
        e.setEsTardia(limite != null && ahora.isAfter(limite));
        e.setFechaEntrega(ahora);
        e.setEstado("entregada");
        e.setCalificacion(null);
        e.setFechaRevision(null);
        entregaRepository.save(e);
        return aEstudiante(a, prorroga.orElse(null), e, insc, ahora);
    }

    // ════════════════════════════════════════════════════════════════ reglas

    /** Fecha límite que aplica al estudiante: la mayor entre su prórroga y la general. */
    static LocalDateTime fechaLimiteDe(Actividad a, ProrrogaActividad p) {
        if (p == null) return a.getFechaLimite();
        if (a.getFechaLimite() == null) return p.getFechaLimite();
        return p.getFechaLimite().isAfter(a.getFechaLimite()) ? p.getFechaLimite() : a.getFechaLimite();
    }

    /** null si el estudiante puede entregar; si no, el motivo para mostrarle. */
    static String motivoNoEntrega(Actividad a, Inscripcion insc, ProrrogaActividad p, EntregaActividad previa, LocalDateTime ahora) {
        String vigente = InscripcionServiceImpl.estadoVigente(insc, ahora);
        if ("completada".equals(vigente)) return "El curso está en modo repaso; ya no recibe entregas";
        if (!"activa".equals(vigente)) return "No tienes acceso a este curso en este momento; revisa su estado en «Mis cursos»";
        if ("cerrada".equals(a.getEstado())) return "La actividad está cerrada; ya no recibe entregas";
        if (a.getFechaDisponible() != null && ahora.isBefore(a.getFechaDisponible())) {
            return "La actividad estará disponible desde el " + a.getFechaDisponible().format(FECHA_HORA);
        }
        if (previa != null && ("revisada".equals(previa.getEstado()) || "rechazada".equals(previa.getEstado()))) {
            return "Tu entrega ya fue calificada";
        }
        LocalDateTime limite = fechaLimiteDe(a, p);
        if (limite != null && ahora.isAfter(limite) && !Boolean.TRUE.equals(a.getPermiteEntregaTardia())
                && !(previa != null && "devuelta".equals(previa.getEstado()))) {
            return "El plazo venció el " + limite.format(FECHA_HORA) + " y esta actividad no admite entregas tardías";
        }
        return null;
    }

    private List<ActividadResponse> paraEstudiante(Inscripcion insc, PerfilEstudiante est, LocalDateTime ahora) {
        List<Actividad> actividades = actividadRepository.findByLeccion_Curso_IdAndLeccion_EstadoAndEstadoInOrderByFechaLimiteAscIdAsc(
                insc.getCurso().getId(), "activa", VISIBLES_ESTUDIANTE);
        if (actividades.isEmpty()) return List.of();
        List<Integer> ids = actividades.stream().map(Actividad::getId).toList();
        Map<Integer, EntregaActividad> entregas = entregaRepository.findByEstudiante_IdAndActividad_IdIn(est.getId(), ids).stream()
                .collect(Collectors.toMap(e -> e.getActividad().getId(), Function.identity(), (x, y) -> x));
        Map<Integer, ProrrogaActividad> prorrogas = prorrogaRepository.findByEstudiante_IdAndActividad_IdIn(est.getId(), ids).stream()
                .collect(Collectors.toMap(p -> p.getActividad().getId(), Function.identity(), (x, y) -> x));
        return actividades.stream()
                .map(a -> aEstudiante(a, prorrogas.get(a.getId()), entregas.get(a.getId()), insc, ahora))
                .toList();
    }

    private List<Inscripcion> estudiantesConAcceso(Curso c) {
        LocalDateTime ahora = LocalDateTime.now();
        return inscripcionRepository.findByCurso_IdOrderByFechaInscripcionAsc(c.getId()).stream()
                .filter(i -> InscripcionServiceImpl.CON_ACCESO.contains(InscripcionServiceImpl.estadoVigente(i, ahora)))
                .toList();
    }

    private void validarFechaDisponible(LocalDateTime disponible, LocalDateTime limite) {
        if (disponible != null && limite != null && !disponible.isBefore(limite)) {
            throw new IllegalArgumentException("La fecha «disponible desde» debe ser anterior a la fecha límite");
        }
    }

    private void aplicarArchivoReferencia(Actividad a, ActividadRequest r) {
        if (r.getArchivoReferenciaUrl() == null) return;
        if (r.getArchivoReferenciaUrl().isBlank()) { a.setArchivoReferenciaUrl(null); a.setArchivoReferenciaNombre(null); return; }
        a.setArchivoReferenciaUrl(sinFirma(r.getArchivoReferenciaUrl()));
        a.setArchivoReferenciaNombre(vacio(r.getArchivoReferenciaNombre()) ? "Archivo de referencia" : r.getArchivoReferenciaNombre().trim());
    }

    private void avisar(Usuario destino, Usuario emisor, Actividad a, String titulo, String mensaje) {
        notificacionRepository.save(Notificacion.builder().usuario(destino).emisor(emisor).tipo("actividad").entidadId(a.getId())
                .titulo(titulo.length() > 200 ? titulo.substring(0, 199) + "…" : titulo).contenido(mensaje).build());
        correoService.avisoCurso(destino.getCorreo(), destino.getNombre(), titulo, HtmlUtils.htmlEscape(mensaje));
    }

    // ════════════════════════════════════════════════════════════════ permisos

    private void exigirLectura(Curso c, Usuario usuario) {
        if (usuario.getTipoUsuario() == RolUsuario.admin) return;
        if (contenidoService.rolEnCurso(c, usuario) == null) throw new SinPermisoException("No eres docente de este curso");
    }

    private void exigirEdicion(Curso c, Usuario usuario) {
        String rol = contenidoService.rolEnCurso(c, usuario);
        if (rol == null) {
            throw new SinPermisoException(usuario.getTipoUsuario() == RolUsuario.admin
                    ? "El Administrador consulta las actividades, pero solo los docentes del curso las gestionan"
                    : "No eres docente de este curso");
        }
        if ("invitado".equals(rol)) throw new SinPermisoException("Los docentes invitados solo pueden consultar las actividades");
        if ("archivado".equals(c.getEstado())) throw new SolicitudInvalidaException("El curso está archivado; no se puede modificar");
    }

    // ════════════════════════════════════════════════════════════════ búsquedas y utilidades

    private static Curso curso(Actividad a) { return a.getLeccion().getCurso(); }

    private Actividad buscarActividad(Integer id) {
        return actividadRepository.findById(id).orElseThrow(() -> new RecursoNoEncontradoException("La actividad indicada no existe"));
    }

    private Leccion buscarLeccion(Integer id) {
        return leccionRepository.findById(id).orElseThrow(() -> new RecursoNoEncontradoException("La lección indicada no existe"));
    }

    private PerfilDocente perfilDocente(Usuario usuario) {
        return perfilDocenteRepository.findByUsuario_Id(usuario.getId())
                .orElseThrow(() -> new SinPermisoException("Esta función es exclusiva de los docentes"));
    }

    private PerfilEstudiante perfilEstudiante(Usuario usuario) {
        return perfilEstudianteRepository.findByUsuario_Id(usuario.getId())
                .orElseThrow(() -> new SinPermisoException("Esta función es exclusiva de los estudiantes"));
    }

    private static String validar(String valor, Set<String> permitidos, String mensaje) {
        String v = valor == null ? "" : valor.trim().toLowerCase();
        if (!permitidos.contains(v)) throw new IllegalArgumentException(mensaje);
        return v;
    }

    private static boolean vacio(String s) { return s == null || s.isBlank(); }

    private static String textoONull(String s) { return vacio(s) ? null : s.trim(); }

    static String sinFirma(String url) { return url != null && url.contains("?") ? url.substring(0, url.indexOf('?')) : url; }

    private static String nombre(Usuario u) { return u == null ? null : (u.getNombre() + " " + (u.getApellido() == null ? "" : u.getApellido())).trim(); }

    // ════════════════════════════════════════════════════════════════ respuestas

    private ActividadResponse.ActividadResponseBuilder base(Actividad a) {
        Leccion l = a.getLeccion();
        return ActividadResponse.builder()
                .id(a.getId()).idLeccion(l.getId()).leccion(l.getNombre())
                .idCurso(l.getCurso().getId()).curso(l.getCurso().getNombre())
                .nombre(a.getNombre()).descripcion(a.getDescripcion()).instrucciones(a.getInstrucciones())
                .tipo(a.getTipo()).fechaDisponible(a.getFechaDisponible()).fechaLimite(a.getFechaLimite())
                .permiteEntregaTardia(a.getPermiteEntregaTardia()).puntajeMaximo(a.getPuntajeMaximo()).estado(a.getEstado())
                .archivoReferenciaUrl(archivoFirma.firmar(a.getArchivoReferenciaUrl())).archivoReferenciaNombre(a.getArchivoReferenciaNombre())
                .creadaPor(a.getDocente() == null ? null : nombre(a.getDocente().getUsuario()));
    }

    ActividadResponse aDocente(Actividad a, boolean completo) {
        ActividadResponse.ActividadResponseBuilder b = base(a)
                .totalEntregas(entregaRepository.countByActividad_Id(a.getId()))
                .sinCalificar(entregaRepository.countByActividad_IdAndEstado(a.getId(), "entregada"));
        List<CambioPlazoActividad> cambios = cambioPlazoRepository.findByActividad_IdOrderByCambiadoEnDesc(a.getId());
        b.plazoAmpliado(!cambios.isEmpty());
        if (!completo) return b.build();

        List<EntregaActividad> entregas = entregaRepository.findByActividad_IdOrderByFechaEntregaAsc(a.getId());
        List<ProrrogaActividad> prorrogas = prorrogaRepository.findByActividad_Id(a.getId());
        Map<Integer, EntregaActividad> porEstudiante = entregas.stream()
                .collect(Collectors.toMap(e -> e.getEstudiante().getId(), Function.identity(), (x, y) -> x));
        Map<Integer, ProrrogaActividad> prorrogaPorEstudiante = prorrogas.stream()
                .collect(Collectors.toMap(p -> p.getEstudiante().getId(), Function.identity(), (x, y) -> x));
        List<ActividadResponse.Seguimiento> seguimiento = estudiantesConAcceso(curso(a)).stream().map(i -> {
            PerfilEstudiante est = i.getEstudiante();
            EntregaActividad e = porEstudiante.get(est.getId());
            ProrrogaActividad p = prorrogaPorEstudiante.get(est.getId());
            return ActividadResponse.Seguimiento.builder()
                    .idEstudiante(est.getId()).estudiante(nombre(est.getUsuario())).correo(est.getUsuario().getCorreo())
                    .fechaLimite(fechaLimiteDe(a, p)).conProrroga(p != null)
                    .estadoEntrega(e == null ? "sin_entregar" : e.getEstado()).calificacion(e == null ? null : e.getCalificacion())
                    .build();
        }).sorted(Comparator.comparing(ActividadResponse.Seguimiento::getEstudiante, String.CASE_INSENSITIVE_ORDER)).toList();

        return b.entregas(entregas.stream().map(this::aEntrega).toList())
                .prorrogas(prorrogas.stream().map(ActividadServiceImpl::aProrroga)
                        .sorted(Comparator.comparing(ActividadResponse.Prorroga::getEstudiante, String.CASE_INSENSITIVE_ORDER)).toList())
                .cambiosPlazo(cambios.stream().map(c -> ActividadResponse.CambioPlazo.builder()
                        .fechaAnterior(c.getFechaAnterior()).fechaNueva(c.getFechaNueva()).motivo(c.getMotivo())
                        .docente(nombre(c.getDocente().getUsuario())).cambiadoEn(c.getCambiadoEn()).build()).toList())
                .estudiantes(seguimiento)
                .build();
    }

    ActividadResponse aEstudiante(Actividad a, ProrrogaActividad p, EntregaActividad e, Inscripcion insc, LocalDateTime ahora) {
        boolean disponible = a.getFechaDisponible() == null || !ahora.isBefore(a.getFechaDisponible());
        LocalDateTime limite = fechaLimiteDe(a, p);
        String motivo = motivoNoEntrega(a, insc, p, e, ahora);
        ActividadResponse.ActividadResponseBuilder b = base(a)
                .miFechaLimite(limite)
                .miProrroga(p == null ? null : aProrroga(p))
                .disponible(disponible)
                .vencida(limite != null && ahora.isAfter(limite))
                .puedeEntregar(motivo == null)
                .motivoNoEntrega(motivo)
                .miEntrega(e == null ? null : aEntrega(e));
        if (!disponible) b.instrucciones(null).archivoReferenciaUrl(null).archivoReferenciaNombre(null);
        return b.build();
    }

    private ActividadResponse.Entrega aEntrega(EntregaActividad e) {
        return ActividadResponse.Entrega.builder()
                .id(e.getId()).idEstudiante(e.getEstudiante().getId()).estudiante(nombre(e.getEstudiante().getUsuario()))
                .archivoUrl(archivoFirma.firmar(e.getUrlArchivo())).nombreArchivo(e.getNombreArchivo()).tipoArchivo(e.getTipoArchivo())
                .tamanioKb(e.getTamanioKb()).comentarioEstudiante(e.getComentarioEstudiante()).esTardia(e.getEsTardia())
                .fechaEntrega(e.getFechaEntrega()).estado(e.getEstado()).calificacion(e.getCalificacion())
                .comentarioRevisor(e.getComentarioRevisor()).sugerencias(e.getSugerencias()).fechaRevision(e.getFechaRevision())
                .revisor(e.getRevisor() == null ? null : nombre(e.getRevisor().getUsuario()))
                .build();
    }

    private static ActividadResponse.Prorroga aProrroga(ProrrogaActividad p) {
        return ActividadResponse.Prorroga.builder()
                .idEstudiante(p.getEstudiante().getId()).estudiante(nombre(p.getEstudiante().getUsuario()))
                .fechaLimite(p.getFechaLimite()).motivo(p.getMotivo())
                .otorgadaPor(p.getDocente() == null ? null : nombre(p.getDocente().getUsuario()))
                .actualizadaEn(p.getActualizadaEn())
                .build();
    }
}
