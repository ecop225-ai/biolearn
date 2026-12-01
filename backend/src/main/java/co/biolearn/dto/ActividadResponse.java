package co.biolearn.dto;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Actividad para el docente (con entregas, prórrogas, historial de plazos y seguimiento por estudiante) o para
 * el estudiante (con su fecha límite propia, si puede entregar y su entrega). Los campos que no aplican van en null.
 */
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class ActividadResponse {
    private Integer id;
    private Integer idLeccion;
    private String leccion;
    private Integer idCurso;
    private String curso;
    private String nombre;
    private String descripcion;
    private String instrucciones;
    private String tipo;
    private LocalDateTime fechaDisponible;
    private LocalDateTime fechaLimite;
    private Boolean permiteEntregaTardia;
    private BigDecimal puntajeMaximo;
    private String estado;
    private String archivoReferenciaUrl;
    private String archivoReferenciaNombre;
    private String creadaPor;

    // ── docente ──
    private Long totalEntregas;
    private Long sinCalificar;
    private Boolean plazoAmpliado;
    private List<Entrega> entregas;
    private List<Prorroga> prorrogas;
    private List<CambioPlazo> cambiosPlazo;
    private List<Seguimiento> estudiantes;

    // ── estudiante ──
    /** Fecha límite que aplica al estudiante: su prórroga o la general. */
    private LocalDateTime miFechaLimite;
    private Prorroga miProrroga;
    private Boolean disponible;
    private Boolean vencida;
    private Boolean puedeEntregar;
    /** Por qué no puede entregar (vacío si puede). */
    private String motivoNoEntrega;
    private Entrega miEntrega;

    @Data @NoArgsConstructor @AllArgsConstructor @Builder
    public static class Entrega {
        private Integer id;
        private Integer idEstudiante;
        private String estudiante;
        private String archivoUrl;
        private String nombreArchivo;
        private String tipoArchivo;
        private Integer tamanioKb;
        private String comentarioEstudiante;
        private Boolean esTardia;
        private LocalDateTime fechaEntrega;
        private String estado;
        private BigDecimal calificacion;
        private String comentarioRevisor;
        private String sugerencias;
        private LocalDateTime fechaRevision;
        private String revisor;
    }

    @Data @NoArgsConstructor @AllArgsConstructor @Builder
    public static class Prorroga {
        private Integer idEstudiante;
        private String estudiante;
        private LocalDateTime fechaLimite;
        private String motivo;
        private String otorgadaPor;
        private LocalDateTime actualizadaEn;
    }

    @Data @NoArgsConstructor @AllArgsConstructor @Builder
    public static class CambioPlazo {
        private LocalDateTime fechaAnterior;
        private LocalDateTime fechaNueva;
        private String motivo;
        private String docente;
        private LocalDateTime cambiadoEn;
    }

    /** Fila de seguimiento: cada estudiante con acceso al curso, su fecha límite y el estado de su entrega. */
    @Data @NoArgsConstructor @AllArgsConstructor @Builder
    public static class Seguimiento {
        private Integer idEstudiante;
        private String estudiante;
        private String correo;
        private LocalDateTime fechaLimite;
        private Boolean conProrroga;
        /** sin_entregar, entregada, revisada, devuelta o rechazada. */
        private String estadoEntrega;
        private BigDecimal calificacion;
    }
}
