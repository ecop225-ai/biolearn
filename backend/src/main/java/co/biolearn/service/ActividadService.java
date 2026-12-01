package co.biolearn.service;

import co.biolearn.dto.*;
import co.biolearn.model.Usuario;

import java.util.List;

/**
 * Actividades de las lecciones (migración 012): el docente las crea, amplía el plazo para todo el curso o da
 * prórrogas individuales, y califica las entregas; el estudiante entrega un archivo y ve su nota y retroalimentación.
 */
public interface ActividadService {

    // ── docente (titular y colaboradores editan; invitados y Administrador consultan) ──
    List<ActividadResponse> listarPorLeccion(Integer idLeccion, Usuario usuario);

    ActividadResponse detalle(Integer idActividad, Usuario usuario);

    ActividadResponse crear(Integer idLeccion, ActividadRequest request, Usuario usuario);

    ActividadResponse actualizar(Integer idActividad, ActividadRequest request, Usuario usuario);

    ActividadResponse cambiarEstado(Integer idActividad, String estado, Usuario usuario);

    ActividadResponse ampliarPlazo(Integer idActividad, PlazoActividadRequest request, Usuario usuario);

    ActividadResponse otorgarProrroga(Integer idActividad, ProrrogaActividadRequest request, Usuario usuario);

    ActividadResponse quitarProrroga(Integer idActividad, Integer idEstudiante, Usuario usuario);

    ActividadResponse calificar(Integer idEntrega, CalificarEntregaRequest request, Usuario usuario);

    // ── estudiante ──
    List<ActividadResponse> misActividades(Usuario usuario);

    List<ActividadResponse> actividadesDelCurso(Integer idCurso, Usuario usuario);

    ActividadResponse entregar(Integer idActividad, EntregaActividadRequest request, Usuario usuario);
}
