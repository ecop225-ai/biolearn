package co.biolearn.dto;

import jakarta.validation.constraints.*;
import lombok.*;

/** Entrega del estudiante: el archivo ya subido con POST /api/archivos (PDF, PNG o JPG de máximo 10 MB). */
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class EntregaActividadRequest {

    @NotBlank(message = "Adjunta el archivo de tu entrega")
    @Pattern(regexp = "^/api/archivos/[0-9a-f-]{36}\\.(pdf|png|jpg)(\\?.*)?$", message = "El archivo debe estar subido a la plataforma (PDF, PNG o JPG)")
    private String archivoUrl;

    @NotBlank(message = "Falta el nombre del archivo")
    @Size(max = 250, message = "El nombre del archivo no puede superar 250 caracteres")
    private String nombreArchivo;

    private Integer tamanioKb;

    @Size(max = 2000, message = "El comentario no puede superar 2000 caracteres")
    private String comentario;
}
