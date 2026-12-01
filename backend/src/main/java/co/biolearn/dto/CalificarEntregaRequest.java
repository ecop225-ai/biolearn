package co.biolearn.dto;

import jakarta.validation.constraints.*;
import lombok.*;

import java.math.BigDecimal;

/**
 * Calificación de una entrega. resultado: aprobada (queda revisada), devuelta (el estudiante corrige y vuelve a
 * entregar; la nota es opcional) o rechazada. La nota va de 0 al puntaje máximo de la actividad.
 */
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class CalificarEntregaRequest {

    @NotBlank(message = "Elige el resultado: aprobada, devuelta o rechazada")
    private String resultado;

    @DecimalMin(value = "0", message = "La nota no puede ser negativa")
    private BigDecimal calificacion;

    @NotBlank(message = "Escribe la retroalimentación para el estudiante")
    @Size(max = 4000, message = "La retroalimentación no puede superar 4000 caracteres")
    private String comentario;

    @Size(max = 4000, message = "Las sugerencias no pueden superar 4000 caracteres")
    private String sugerencias;
}
