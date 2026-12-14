package co.biolearn.dto;

import jakarta.validation.constraints.Size;
import lombok.*;

/**
 * Datos de la pasarela de pruebas, como en el sandbox de Wompi:
 * tarjeta → numeroTarjeta; nequi → telefono; pse → banco ("1" aprueba, "2" rechaza).
 * Los límites de tamaño se agregaron en la revisión I-03 (14/12/2026): eran los únicos datos de Pagos sin límite.
 */
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class PagoPasarelaRequest {
    @Size(max = 25, message = "El número de tarjeta admite máximo 25 caracteres")
    private String numeroTarjeta;

    @Size(max = 20, message = "El teléfono admite máximo 20 caracteres")
    private String telefono;

    @Size(max = 80, message = "El banco admite máximo 80 caracteres")
    private String banco;
}
