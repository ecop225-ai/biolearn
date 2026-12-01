package co.biolearn.controller;

import co.biolearn.dto.*;
import co.biolearn.security.CustomUserDetails;
import co.biolearn.service.ActividadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Actividades de las lecciones (migración 012), lado del docente. Consultan los docentes del curso y el
 * Administrador; gestionan y califican el titular y los colaboradores. Nada se borra: se inactiva o se cierra.
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Actividades (docente)", description = "Tareas de cada lección, plazos, prórrogas y calificación de entregas")
public class ActividadController {

    private final ActividadService servicio;

    @GetMapping("/lecciones/{id}/actividades")
    @PreAuthorize("hasAnyRole('DOCENTE','ADMIN')")
    @Operation(summary = "Actividades de la lección con el número de entregas y las que faltan por calificar")
    public ResponseEntity<List<ActividadResponse>> listar(@PathVariable Integer id, @AuthenticationPrincipal CustomUserDetails u) {
        return ResponseEntity.ok(servicio.listarPorLeccion(id, u.getUsuario()));
    }

    @PostMapping("/lecciones/{id}/actividades")
    @PreAuthorize("hasRole('DOCENTE')")
    @Operation(summary = "Crea una actividad activa (nombre y fecha límite obligatorios; puntaje de 1 a 100, 10 por defecto)")
    public ResponseEntity<ActividadResponse> crear(@PathVariable Integer id, @Valid @RequestBody ActividadRequest request, @AuthenticationPrincipal CustomUserDetails u) {
        return ResponseEntity.status(HttpStatus.CREATED).body(servicio.crear(id, request, u.getUsuario()));
    }

    @GetMapping("/actividades/{id}")
    @PreAuthorize("hasAnyRole('DOCENTE','ADMIN')")
    @Operation(summary = "Detalle: entregas, prórrogas, historial de plazos y seguimiento de cada estudiante del curso")
    public ResponseEntity<ActividadResponse> detalle(@PathVariable Integer id, @AuthenticationPrincipal CustomUserDetails u) {
        return ResponseEntity.ok(servicio.detalle(id, u.getUsuario()));
    }

    @PatchMapping("/actividades/{id}")
    @PreAuthorize("hasRole('DOCENTE')")
    @Operation(summary = "Edita la actividad (la fecha límite solo se cambia aquí mientras los estudiantes aún no la ven)")
    public ResponseEntity<ActividadResponse> actualizar(@PathVariable Integer id, @Valid @RequestBody ActividadRequest request, @AuthenticationPrincipal CustomUserDetails u) {
        return ResponseEntity.ok(servicio.actualizar(id, request, u.getUsuario()));
    }

    @PatchMapping("/actividades/{id}/estado")
    @PreAuthorize("hasRole('DOCENTE')")
    @Operation(summary = "Cambia el estado: activa (recibe entregas), cerrada (ya no recibe) o inactiva (oculta a los estudiantes)")
    public ResponseEntity<ActividadResponse> estado(@PathVariable Integer id, @Valid @RequestBody CambiarEstadoRequest request, @AuthenticationPrincipal CustomUserDetails u) {
        return ResponseEntity.ok(servicio.cambiarEstado(id, request.getEstado(), u.getUsuario()));
    }

    @PatchMapping("/actividades/{id}/plazo")
    @PreAuthorize("hasRole('DOCENTE')")
    @Operation(summary = "Amplía la fecha límite para todo el curso con un motivo; queda en el historial y se avisa a los estudiantes")
    public ResponseEntity<ActividadResponse> plazo(@PathVariable Integer id, @Valid @RequestBody PlazoActividadRequest request, @AuthenticationPrincipal CustomUserDetails u) {
        return ResponseEntity.ok(servicio.ampliarPlazo(id, request, u.getUsuario()));
    }

    @PutMapping("/actividades/{id}/prorrogas")
    @PreAuthorize("hasRole('DOCENTE')")
    @Operation(summary = "Da (o cambia) la prórroga de un estudiante: una fecha límite propia, posterior a la general, con su motivo")
    public ResponseEntity<ActividadResponse> prorroga(@PathVariable Integer id, @Valid @RequestBody ProrrogaActividadRequest request, @AuthenticationPrincipal CustomUserDetails u) {
        return ResponseEntity.ok(servicio.otorgarProrroga(id, request, u.getUsuario()));
    }

    @DeleteMapping("/actividades/{id}/prorrogas/{idEstudiante}")
    @PreAuthorize("hasRole('DOCENTE')")
    @Operation(summary = "Quita la prórroga de un estudiante: vuelve a regir la fecha límite general")
    public ResponseEntity<ActividadResponse> quitarProrroga(@PathVariable Integer id, @PathVariable Integer idEstudiante, @AuthenticationPrincipal CustomUserDetails u) {
        return ResponseEntity.ok(servicio.quitarProrroga(id, idEstudiante, u.getUsuario()));
    }

    @PatchMapping("/entregas/{id}/calificacion")
    @PreAuthorize("hasRole('DOCENTE')")
    @Operation(summary = "Califica una entrega: aprobada, devuelta (el estudiante corrige y vuelve a entregar) o rechazada, con retroalimentación")
    public ResponseEntity<ActividadResponse> calificar(@PathVariable Integer id, @Valid @RequestBody CalificarEntregaRequest request, @AuthenticationPrincipal CustomUserDetails u) {
        return ResponseEntity.ok(servicio.calificar(id, request, u.getUsuario()));
    }
}
