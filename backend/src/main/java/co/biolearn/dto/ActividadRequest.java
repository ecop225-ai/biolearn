package co.biolearn.dto;

import jakarta.validation.constraints.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Crear o editar una actividad. Al crear, nombre y fecha límite son obligatorios (se valida en el servicio).
 * Al editar, la fecha límite no se cambia aquí: se amplía con PATCH /api/actividades/{id}/plazo y un motivo.
 */
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class ActividadRequest {

    @Size(max = 250, message = "El nombre no puede superar 250 caracteres")
    private String nombre;

    @Size(max = 2000, message = "La descripción no puede superar 2000 caracteres")
    private String descripcion;

    /** HTML del editor enriquecido; el servidor lo limpia. */
    private String instrucciones;

    /** tarea, proyecto, investigacion, ejercicio u otro. */
    private String tipo;

    private LocalDateTime fechaDisponible;

    private LocalDateTime fechaLimite;

    private Boolean permiteEntregaTardia;

    @DecimalMin(value = "1", message = "El puntaje máximo debe estar entre 1 y 100")
    @DecimalMax(value = "100", message = "El puntaje máximo debe estar entre 1 y 100")
    private BigDecimal puntajeMaximo;

    /** Plantilla o guía para el estudiante: un archivo subido (/api/archivos/…). Vacío lo quita. */
    @Size(max = 500)
    @Pattern(regexp = "^$|^/api/archivos/[0-9a-f-]{36}\\.(pdf|png|jpg)(\\?.*)?$", message = "El archivo de referencia debe ser un archivo subido a la plataforma")
    private String archivoReferenciaUrl;

    @Size(max = 250, message = "El nombre del archivo no puede superar 250 caracteres")
    private String archivoReferenciaNombre;
}
