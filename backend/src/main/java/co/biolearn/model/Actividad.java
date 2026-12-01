package co.biolearn.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Actividad (tarea) de una lección (migración 012). Estados: activa (recibe entregas), cerrada (ya no recibe,
 * los estudiantes ven sus notas) e inactiva (oculta para los estudiantes). La fecha límite general solo se amplía
 * con un motivo que queda en cambio_plazo_actividad; a un estudiante puntual se le da una prórroga.
 */
@Entity
@Table(name = "actividad")
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class Actividad {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_actividad")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_leccion", nullable = false)
    private Leccion leccion;

    /** Docente que la creó. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_docente", nullable = false)
    private PerfilDocente docente;

    @Column(name = "nombre", nullable = false, length = 250)
    private String nombre;

    @Column(name = "descripcion", columnDefinition = "TEXT")
    private String descripcion;

    /** HTML del editor enriquecido, limpiado con ContenidoHtmlSanitizer. */
    @Column(name = "instrucciones", columnDefinition = "TEXT")
    private String instrucciones;

    @Column(name = "archivo_referencia_url", length = 500)
    private String archivoReferenciaUrl;

    @Column(name = "archivo_referencia_nombre", length = 250)
    private String archivoReferenciaNombre;

    /** tarea, proyecto, investigacion, ejercicio u otro. */
    @Column(name = "tipo", nullable = false, length = 20)
    @Builder.Default
    private String tipo = "tarea";

    @Column(name = "fecha_disponible")
    private LocalDateTime fechaDisponible;

    @Column(name = "fecha_limite")
    private LocalDateTime fechaLimite;

    @Column(name = "permite_entrega_tardia", nullable = false)
    @Builder.Default
    private Boolean permiteEntregaTardia = false;

    @Column(name = "puntaje_maximo", nullable = false, precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal puntajeMaximo = BigDecimal.TEN;

    @Column(name = "estado", nullable = false, length = 20)
    @Builder.Default
    private String estado = "activa";

    @Column(name = "creado_en", nullable = false, updatable = false)
    private LocalDateTime creadoEn;

    @Column(name = "actualizado_en", nullable = false)
    private LocalDateTime actualizadoEn;

    @PrePersist
    protected void alCrear() { creadoEn = actualizadoEn = LocalDateTime.now(); }

    @PreUpdate
    protected void alActualizar() { actualizadoEn = LocalDateTime.now(); }
}
