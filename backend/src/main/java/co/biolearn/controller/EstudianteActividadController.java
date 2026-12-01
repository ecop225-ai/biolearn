package co.biolearn.controller;

import co.biolearn.dto.*;
import co.biolearn.security.CustomUserDetails;
import co.biolearn.service.ActividadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Actividades del estudiante (migración 012): las de sus cursos con acceso, su fecha límite, su entrega y su nota. */
@RestController
@RequestMapping("/api/estudiante")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasRole('ESTUDIANTE')")
@Tag(name = "Estudiante: actividades", description = "Actividades de mis cursos, entregas y calificaciones")
public class EstudianteActividadController {

    private final ActividadService servicio;

    @GetMapping("/actividades")
    @Operation(summary = "Mis actividades de todos mis cursos con acceso, ordenadas por mi fecha límite")
    public ResponseEntity<List<ActividadResponse>> mias(@AuthenticationPrincipal CustomUserDetails u) {
        return ResponseEntity.ok(servicio.misActividades(u.getUsuario()));
    }

    @GetMapping("/cursos/{idCurso}/actividades")
    @Operation(summary = "Actividades de un curso en el que estoy inscrito")
    public ResponseEntity<List<ActividadResponse>> delCurso(@PathVariable Integer idCurso, @AuthenticationPrincipal CustomUserDetails u) {
        return ResponseEntity.ok(servicio.actividadesDelCurso(idCurso, u.getUsuario()));
    }

    @PutMapping("/actividades/{id}/entrega")
    @Operation(summary = "Entrega (o vuelve a entregar) la actividad con un archivo subido antes con POST /api/archivos")
    public ResponseEntity<ActividadResponse> entregar(@PathVariable Integer id, @Valid @RequestBody EntregaActividadRequest request, @AuthenticationPrincipal CustomUserDetails u) {
        return ResponseEntity.ok(servicio.entregar(id, request, u.getUsuario()));
    }
}
