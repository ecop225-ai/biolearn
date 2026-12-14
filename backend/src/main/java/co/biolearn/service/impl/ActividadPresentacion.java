package co.biolearn.service.impl;

import co.biolearn.dto.ActividadResponse;
import co.biolearn.model.*;
import co.biolearn.service.ArchivoFirma;

/** Cómo se presentan las actividades, las entregas, las prórrogas y los cambios de plazo en las respuestas de la API. */
final class ActividadPresentacion {

    private ActividadPresentacion() { }

    static String sinFirma(String url) { return url != null && url.contains("?") ? url.substring(0, url.indexOf('?')) : url; }

    static String nombre(Usuario u) { return u == null ? null : (u.getNombre() + " " + (u.getApellido() == null ? "" : u.getApellido())).trim(); }

    static ActividadResponse.Prorroga aProrroga(ProrrogaActividad p) {
        return ActividadResponse.Prorroga.builder()
                .idEstudiante(p.getEstudiante().getId()).estudiante(nombre(p.getEstudiante().getUsuario()))
                .fechaLimite(p.getFechaLimite()).motivo(p.getMotivo())
                .otorgadaPor(p.getDocente() == null ? null : nombre(p.getDocente().getUsuario()))
                .actualizadaEn(p.getActualizadaEn())
                .build();
    }

    /** Datos comunes de la actividad; los archivos salen con su enlace firmado. */
    static ActividadResponse.ActividadResponseBuilder base(Actividad a, ArchivoFirma archivoFirma) {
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

    static ActividadResponse.Entrega entrega(EntregaActividad e, ArchivoFirma archivoFirma) {
        return ActividadResponse.Entrega.builder()
                .id(e.getId()).idEstudiante(e.getEstudiante().getId()).estudiante(nombre(e.getEstudiante().getUsuario()))
                .archivoUrl(archivoFirma.firmar(e.getUrlArchivo())).nombreArchivo(e.getNombreArchivo()).tipoArchivo(e.getTipoArchivo())
                .tamanioKb(e.getTamanioKb()).comentarioEstudiante(e.getComentarioEstudiante()).esTardia(e.getEsTardia())
                .fechaEntrega(e.getFechaEntrega()).estado(e.getEstado()).calificacion(e.getCalificacion())
                .comentarioRevisor(e.getComentarioRevisor()).sugerencias(e.getSugerencias()).fechaRevision(e.getFechaRevision())
                .revisor(e.getRevisor() == null ? null : nombre(e.getRevisor().getUsuario()))
                .build();
    }

    /** Una ampliación del plazo de la actividad, para el historial. */
    static ActividadResponse.CambioPlazo cambioPlazo(CambioPlazoActividad c) {
        return ActividadResponse.CambioPlazo.builder()
                .fechaAnterior(c.getFechaAnterior()).fechaNueva(c.getFechaNueva()).motivo(c.getMotivo())
                .docente(nombre(c.getDocente().getUsuario())).cambiadoEn(c.getCambiadoEn()).build();
    }
}
