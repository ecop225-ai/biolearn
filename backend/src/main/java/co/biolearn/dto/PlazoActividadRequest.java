package co.biolearn.dto;

import jakarta.validation.constraints.*;
import lombok.*;

import java.time.LocalDateTime;

/** Ampliar la fecha límite de una actividad para todo el curso (queda en el historial con el motivo). */
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class PlazoActividadRequest {

    @NotNull(message = "La nueva fecha límite es obligatoria")
    @Future(message = "La nueva fecha límite debe ser posterior a hoy")
    private LocalDateTime fechaLimite;

    @NotBlank(message = "Escribe el motivo del cambio de plazo")
    @Size(max = 500, message = "El motivo no puede superar 500 caracteres")
    private String motivo;
}
