package co.biolearn.service.impl;

import co.biolearn.model.*;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Set;

/**
 * Reglas de las actividades, sin acceso a la base de datos: qué fecha límite aplica a cada estudiante (la general o su
 * prórroga) y si puede entregar en este momento, con el motivo cuando no puede.
 */
final class ActividadReglas {

    private ActividadReglas() { }

    /** Fechas en los mensajes: 15/12/2026 23:59. */
    static final DateTimeFormatter FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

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

    static String validar(String valor, Set<String> permitidos, String mensaje) {
        String v = valor == null ? "" : valor.trim().toLowerCase();
        if (!permitidos.contains(v)) throw new IllegalArgumentException(mensaje);
        return v;
    }
}
