package co.biolearn.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Entrega de un estudiante (una por actividad, uq_entrega_actividad). Estados: entregada (pendiente de calificar),
 * revisada (calificada), devuelta (el docente pide correcciones: el estudiante puede volver a entregar) y rechazada.
 */
@Entity
@Table(name = "entrega_actividad")
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class EntregaActividad {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_entrega")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_actividad", nullable = false)
    private Actividad actividad;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_estudiante", nullable = false)
    private PerfilEstudiante estudiante;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_revisor")
    private PerfilDocente revisor;

    @Column(name = "nombre_archivo", nullable = false, length = 250)
    private String nombreArchivo;

    @Column(name = "url_archivo", nullable = false, length = 1000)
    private String urlArchivo;

    /** documento, video, audio, imagen, presentacion u otro. */
    @Column(name = "tipo_archivo", nullable = false, length = 20)
    private String tipoArchivo;

    @Column(name = "tamanio_kb")
    private Integer tamanioKb;

    @Column(name = "comentario_estudiante", columnDefinition = "TEXT")
    private String comentarioEstudiante;

    @Column(name = "es_tardia", nullable = false)
    @Builder.Default
    private Boolean esTardia = false;

    @Column(name = "calificacion", precision = 10, scale = 2)
    private BigDecimal calificacion;

    @Column(name = "comentario_revisor", columnDefinition = "TEXT")
    private String comentarioRevisor;

    @Column(name = "sugerencias", columnDefinition = "TEXT")
    private String sugerencias;

    @Column(name = "fecha_entrega", nullable = false)
    private LocalDateTime fechaEntrega;

    @Column(name = "fecha_revision")
    private LocalDateTime fechaRevision;

    @Column(name = "estado", nullable = false, length = 20)
    @Builder.Default
    private String estado = "entregada";
}
