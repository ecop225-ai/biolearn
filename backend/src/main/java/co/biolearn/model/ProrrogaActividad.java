package co.biolearn.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** Prórroga individual (migración 012): para ese estudiante reemplaza la fecha límite general de la actividad. */
@Entity
@Table(name = "prorroga_actividad")
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class ProrrogaActividad {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_prorroga")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_actividad", nullable = false)
    private Actividad actividad;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_estudiante", nullable = false)
    private PerfilEstudiante estudiante;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_docente", nullable = false)
    private PerfilDocente docente;

    @Column(name = "fecha_limite", nullable = false)
    private LocalDateTime fechaLimite;

    @Column(name = "motivo", nullable = false, length = 500)
    private String motivo;

    @Column(name = "creada_en", nullable = false, updatable = false)
    private LocalDateTime creadaEn;

    @Column(name = "actualizada_en", nullable = false)
    private LocalDateTime actualizadaEn;

    @PrePersist
    protected void alCrear() { creadaEn = actualizadaEn = LocalDateTime.now(); }

    @PreUpdate
    protected void alActualizar() { actualizadaEn = LocalDateTime.now(); }
}
