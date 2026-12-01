package co.biolearn.dto;

import jakarta.validation.constraints.*;
import lombok.*;

import java.time.LocalDateTime;

/** Prórroga para un estudiante: una fecha límite propia, posterior a la general. */
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class ProrrogaActividadRequest {

    @NotNull(message = "Elige el estudiante")
    private Integer idEstudiante;

    @NotNull(message = "La fecha de la prórroga es obligatoria")
    @Future(message = "La fecha de la prórroga debe ser posterior a hoy")
    private LocalDateTime fechaLimite;

    @NotBlank(message = "Escribe el motivo de la prórroga")
    @Size(max = 500, message = "El motivo no puede superar 500 caracteres")
    private String motivo;
}
