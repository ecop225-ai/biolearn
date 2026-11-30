package co.biolearn.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/** Cambio de contraseña desde «Mi perfil»: el usuario con sesión iniciada confirma su contraseña actual. */
@Data
public class CambiarPasswordRequest {

    @NotBlank(message = "Escribe tu contraseña actual")
    private String contrasenaActual;

    @NotBlank(message = "La nueva contraseña es obligatoria")
    @Pattern(regexp = PoliticaContrasena.PATRON, message = PoliticaContrasena.MENSAJE)
    private String nuevaContrasena;

    @NotBlank(message = "Repite la nueva contraseña")
    private String confirmarContrasena;
}
