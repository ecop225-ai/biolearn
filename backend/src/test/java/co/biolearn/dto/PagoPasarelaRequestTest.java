package co.biolearn.dto;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("PagoPasarelaRequest — límites de tamaño de los datos de la pasarela (revisión I-03)")
class PagoPasarelaRequestTest {

    private final Validator validador = Validation.buildDefaultValidatorFactory().getValidator();

    @Test @DisplayName("Los datos normales de prueba (tarjeta, Nequi, banco) pasan; los vacíos también, porque cada medio usa solo uno")
    void validos() {
        assertThat(validador.validate(PagoPasarelaRequest.builder().numeroTarjeta("4242 4242 4242 4242").build())).isEmpty();
        assertThat(validador.validate(PagoPasarelaRequest.builder().telefono("3991111111").build())).isEmpty();
        assertThat(validador.validate(PagoPasarelaRequest.builder().banco("1").build())).isEmpty();
        assertThat(validador.validate(new PagoPasarelaRequest())).isEmpty();
    }

    @Test @DisplayName("Un texto demasiado largo en cualquier campo se rechaza con un mensaje claro")
    void demasiadoLargos() {
        String largo = "9".repeat(200);
        assertThat(validador.validate(PagoPasarelaRequest.builder().numeroTarjeta(largo).build()))
                .extracting(v -> v.getMessage()).containsExactly("El número de tarjeta admite máximo 25 caracteres");
        assertThat(validador.validate(PagoPasarelaRequest.builder().telefono(largo).build())).hasSize(1);
        assertThat(validador.validate(PagoPasarelaRequest.builder().banco(largo).build())).hasSize(1);
    }
}
