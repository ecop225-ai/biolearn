package co.biolearn.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** Historial de ampliaciones de la fecha límite general de una actividad (migración 012). */
@Entity
@Table(name = "cambio_plazo_actividad")
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class CambioPlazoActividad {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_cambio")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_actividad", nullable = false)
    private Actividad actividad;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_docente", nullable = false)
    private PerfilDocente docente;

    @Column(name = "fecha_anterior")
    private LocalDateTime fechaAnterior;

    @Column(name = "fecha_nueva", nullable = false)
    private LocalDateTime fechaNueva;

    @Column(name = "motivo", nullable = false, length = 500)
    private String motivo;

    @Column(name = "cambiado_en", nullable = false, updatable = false)
    private LocalDateTime cambiadoEn;

    @PrePersist
    protected void alCrear() { cambiadoEn = LocalDateTime.now(); }
}
