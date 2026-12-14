package co.biolearn.service.impl;

import co.biolearn.dto.*;
import co.biolearn.enums.RolUsuario;
import co.biolearn.exception.RecursoNoEncontradoException;
import co.biolearn.exception.SinPermisoException;
import co.biolearn.exception.SolicitudInvalidaException;
import co.biolearn.model.*;
import co.biolearn.repository.*;
import co.biolearn.service.ArchivoFirma;
import co.biolearn.service.CorreoService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ActividadServiceImpl — actividades, plazos, prórrogas y entregas (migración 012)")
class ActividadServiceImplTest {

    @Mock private ActividadRepository actividadRepository;
    @Mock private EntregaActividadRepository entregaRepository;
    @Mock private ProrrogaActividadRepository prorrogaRepository;
    @Mock private CambioPlazoActividadRepository cambioPlazoRepository;
    @Mock private LeccionRepository leccionRepository;
    @Mock private InscripcionRepository inscripcionRepository;
    @Mock private PerfilDocenteRepository perfilDocenteRepository;
    @Mock private PerfilEstudianteRepository perfilEstudianteRepository;
    @Mock private NotificacionRepository notificacionRepository;
    @Mock private ContenidoCursoServiceImpl contenidoService;
    @Mock private CorreoService correoService;
    @Mock private ArchivoFirma archivoFirma;

    @InjectMocks private ActividadServiceImpl servicio;

    private Usuario titularU, invitadoU, ajenoU, adminU, estU;
    private PerfilDocente titular;
    private PerfilEstudiante est;
    private Curso curso;
    private Leccion leccion;
    private Actividad actividad;
    private Inscripcion insc;
    private final LocalDateTime ahora = LocalDateTime.now();

    private static Usuario usuario(int id, RolUsuario rol) {
        return Usuario.builder().id(id).nombre("Nombre" + id).apellido("Apellido").correo(id + "@biolearn.co").tipoUsuario(rol).build();
    }

    @BeforeEach
    void datos() {
        titularU = usuario(20, RolUsuario.docente); invitadoU = usuario(22, RolUsuario.docente);
        ajenoU = usuario(23, RolUsuario.docente); adminU = usuario(1, RolUsuario.admin); estU = usuario(30, RolUsuario.estudiante);
        titular = PerfilDocente.builder().id(5).usuario(titularU).build();
        when(perfilDocenteRepository.findByUsuario_Id(20)).thenReturn(Optional.of(titular));
        est = PerfilEstudiante.builder().id(9).usuario(estU).build();
        when(perfilEstudianteRepository.findByUsuario_Id(30)).thenReturn(Optional.of(est));

        curso = Curso.builder().id(10).nombre("Genética básica").estado("activo").build();
        leccion = Leccion.builder().id(100).curso(curso).nombre("Herencia").orden(1).tipo("practica").estado("activa").build();
        when(leccionRepository.findById(100)).thenReturn(Optional.of(leccion));
        when(contenidoService.rolEnCurso(curso, titularU)).thenReturn("titular");
        when(contenidoService.rolEnCurso(curso, invitadoU)).thenReturn("invitado");
        when(contenidoService.rolEnCurso(curso, ajenoU)).thenReturn(null);
        when(contenidoService.rolEnCurso(curso, adminU)).thenReturn(null);

        actividad = Actividad.builder().id(500).leccion(leccion).docente(titular).nombre("Cruces de Punnett").tipo("tarea")
                .fechaLimite(ahora.plusDays(5)).puntajeMaximo(BigDecimal.TEN).permiteEntregaTardia(false).estado("activa").build();
        when(actividadRepository.findById(500)).thenReturn(Optional.of(actividad));
        when(actividadRepository.save(any(Actividad.class))).thenAnswer(i -> { Actividad a = i.getArgument(0); if (a.getId() == null) a.setId(501); return a; });

        insc = Inscripcion.builder().id(700).curso(curso).estudiante(est).estado("activa").accesoHasta(ahora.plusMonths(6)).build();
        when(inscripcionRepository.findByCurso_IdAndEstudiante_Id(10, 9)).thenReturn(Optional.of(insc));
        when(inscripcionRepository.findByCurso_IdOrderByFechaInscripcionAsc(10)).thenReturn(List.of(insc));
        when(inscripcionRepository.findByEstudiante_IdOrderByFechaInscripcionDesc(9)).thenReturn(List.of(insc));

        when(entregaRepository.findByActividad_IdAndEstudiante_Id(anyInt(), anyInt())).thenReturn(Optional.empty());
        when(prorrogaRepository.findByActividad_IdAndEstudiante_Id(anyInt(), anyInt())).thenReturn(Optional.empty());
        when(entregaRepository.findByActividad_IdOrderByFechaEntregaAsc(anyInt())).thenReturn(List.of());
        when(prorrogaRepository.findByActividad_Id(anyInt())).thenReturn(List.of());
        when(cambioPlazoRepository.findByActividad_IdOrderByCambiadoEnDesc(anyInt())).thenReturn(List.of());
        when(entregaRepository.save(any(EntregaActividad.class))).thenAnswer(i -> { EntregaActividad e = i.getArgument(0); if (e.getId() == null) e.setId(900); return e; });
        when(archivoFirma.firmar(any())).thenAnswer(i -> i.getArgument(0));
    }

    private ActividadRequest nueva() {
        return ActividadRequest.builder().nombre("Mapa conceptual").fechaLimite(ahora.plusDays(7)).build();
    }

    private EntregaActividadRequest entrega() {
        return EntregaActividadRequest.builder().archivoUrl("/api/archivos/123e4567-e89b-12d3-a456-426614174000.pdf?exp=1&firma=x")
                .nombreArchivo("mi_taller.pdf").comentario("Adjunto mi taller").build();
    }

    @Nested
    @DisplayName("Crear y editar")
    class CrearEditar {

        @Test
        @DisplayName("El titular crea una actividad activa con puntaje 10 por defecto y las instrucciones limpias")
        void creaActividad() {
            ActividadRequest r = nueva();
            r.setInstrucciones("<p>Lee el texto</p><script>alert(1)</script>");
            ActividadResponse res = servicio.crear(100, r, titularU);
            ArgumentCaptor<Actividad> c = ArgumentCaptor.forClass(Actividad.class);
            verify(actividadRepository).save(c.capture());
            assertThat(c.getValue().getEstado()).isEqualTo("activa");
            assertThat(c.getValue().getPuntajeMaximo()).isEqualByComparingTo("10");
            assertThat(c.getValue().getInstrucciones()).contains("Lee el texto").doesNotContain("script");
            assertThat(res.getId()).isEqualTo(501);
        }

        @Test
        @DisplayName("Sin fecha límite o con una fecha pasada no se crea (400)")
        void fechaLimiteObligatoria() {
            ActividadRequest sin = nueva(); sin.setFechaLimite(null);
            assertThatThrownBy(() -> servicio.crear(100, sin, titularU)).isInstanceOf(IllegalArgumentException.class);
            ActividadRequest pasada = nueva(); pasada.setFechaLimite(ahora.minusDays(1));
            assertThatThrownBy(() -> servicio.crear(100, pasada, titularU)).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("Un docente invitado, uno ajeno o el Administrador no crean actividades (403)")
        void sinPermiso() {
            assertThatThrownBy(() -> servicio.crear(100, nueva(), invitadoU)).isInstanceOf(SinPermisoException.class);
            assertThatThrownBy(() -> servicio.crear(100, nueva(), ajenoU)).isInstanceOf(SinPermisoException.class);
            assertThatThrownBy(() -> servicio.crear(100, nueva(), adminU)).isInstanceOf(SinPermisoException.class);
        }

        @Test
        @DisplayName("El Administrador y los invitados sí consultan las actividades")
        void consultaAdmin() {
            when(actividadRepository.findByLeccion_IdOrderByFechaLimiteAscIdAsc(100)).thenReturn(List.of(actividad));
            assertThat(servicio.listarPorLeccion(100, adminU)).hasSize(1);
            assertThat(servicio.listarPorLeccion(100, invitadoU)).hasSize(1);
        }

        @Test
        @DisplayName("Si los estudiantes ya ven la actividad, la fecha límite no se edita: se usa «Ampliar plazo» (409)")
        void fechaNoEditable() {
            ActividadRequest r = ActividadRequest.builder().fechaLimite(ahora.plusDays(20)).build();
            assertThatThrownBy(() -> servicio.actualizar(500, r, titularU))
                    .isInstanceOf(SolicitudInvalidaException.class).hasMessageContaining("Ampliar plazo");
        }

        @Test
        @DisplayName("Mientras la actividad no está disponible, la fecha límite sí se edita")
        void fechaEditableAntesDeDisponible() {
            actividad.setFechaDisponible(ahora.plusDays(2));
            servicio.actualizar(500, ActividadRequest.builder().fechaLimite(ahora.plusDays(20)).build(), titularU);
            assertThat(actividad.getFechaLimite()).isEqualTo(ahora.plusDays(20));
        }

        @Test
        @DisplayName("No se baja el puntaje máximo por debajo de una nota ya puesta (409)")
        void puntajeMenorQueNota() {
            EntregaActividad e = EntregaActividad.builder().id(900).actividad(actividad).estudiante(est).calificacion(new BigDecimal("8")).estado("revisada").build();
            when(entregaRepository.findByActividad_IdOrderByFechaEntregaAsc(500)).thenReturn(List.of(e));
            ActividadRequest r = ActividadRequest.builder().puntajeMaximo(new BigDecimal("5")).build();
            assertThatThrownBy(() -> servicio.actualizar(500, r, titularU)).isInstanceOf(SolicitudInvalidaException.class);
        }
    }

    @Nested
    @DisplayName("Ampliar plazo y prórrogas")
    class Plazos {

        @Test
        @DisplayName("Ampliar el plazo guarda el historial con el motivo, reabre una actividad cerrada y avisa a los estudiantes")
        void ampliaPlazo() {
            actividad.setEstado("cerrada");
            LocalDateTime anterior = actividad.getFechaLimite();
            servicio.ampliarPlazo(500, new PlazoActividadRequest(ahora.plusDays(12), "Paro de transporte"), titularU);
            ArgumentCaptor<CambioPlazoActividad> c = ArgumentCaptor.forClass(CambioPlazoActividad.class);
            verify(cambioPlazoRepository).save(c.capture());
            assertThat(c.getValue().getFechaAnterior()).isEqualTo(anterior);
            assertThat(c.getValue().getMotivo()).isEqualTo("Paro de transporte");
            assertThat(actividad.getFechaLimite()).isEqualTo(ahora.plusDays(12));
            assertThat(actividad.getEstado()).isEqualTo("activa");
            verify(notificacionRepository).save(argThat(n -> "actividad".equals(n.getTipo()) && n.getUsuario() == estU));
            verify(correoService).avisoCurso(eq("30@biolearn.co"), any(), contains("Nuevo plazo"), contains("Paro de transporte"));
        }

        @Test
        @DisplayName("La nueva fecha debe ser posterior a la actual (409)")
        void plazoSoloAmplia() {
            assertThatThrownBy(() -> servicio.ampliarPlazo(500, new PlazoActividadRequest(ahora.plusDays(2), "x"), titularU))
                    .isInstanceOf(SolicitudInvalidaException.class);
            verify(cambioPlazoRepository, never()).save(any());
        }

        @Test
        @DisplayName("La prórroga de un estudiante queda con su motivo y se le avisa")
        void daProrroga() {
            servicio.otorgarProrroga(500, new ProrrogaActividadRequest(9, ahora.plusDays(10), "Incapacidad médica"), titularU);
            ArgumentCaptor<ProrrogaActividad> c = ArgumentCaptor.forClass(ProrrogaActividad.class);
            verify(prorrogaRepository).save(c.capture());
            assertThat(c.getValue().getEstudiante()).isSameAs(est);
            assertThat(c.getValue().getDocente()).isSameAs(titular);
            assertThat(c.getValue().getMotivo()).isEqualTo("Incapacidad médica");
            verify(notificacionRepository).save(argThat(n -> n.getTitulo().contains("prórroga")));
        }

        @Test
        @DisplayName("La prórroga debe terminar después de la fecha general (409)")
        void prorrogaAnterior() {
            assertThatThrownBy(() -> servicio.otorgarProrroga(500, new ProrrogaActividadRequest(9, ahora.plusDays(3), "x"), titularU))
                    .isInstanceOf(SolicitudInvalidaException.class).hasMessageContaining("fecha límite general");
        }

        @Test
        @DisplayName("No hay prórroga para quien no tiene inscripción activa en el curso (409)")
        void prorrogaSinInscripcion() {
            when(inscripcionRepository.findByCurso_IdAndEstudiante_Id(10, 77)).thenReturn(Optional.empty());
            assertThatThrownBy(() -> servicio.otorgarProrroga(500, new ProrrogaActividadRequest(77, ahora.plusDays(10), "x"), titularU))
                    .isInstanceOf(SolicitudInvalidaException.class);
        }

        @Test
        @DisplayName("La fecha que aplica al estudiante es la mayor entre su prórroga y la general")
        void fechaQueAplica() {
            ProrrogaActividad p = ProrrogaActividad.builder().fechaLimite(ahora.plusDays(10)).build();
            assertThat(ActividadReglas.fechaLimiteDe(actividad, p)).isEqualTo(ahora.plusDays(10));
            actividad.setFechaLimite(ahora.plusDays(15));   // después se amplió el plazo general
            assertThat(ActividadReglas.fechaLimiteDe(actividad, p)).isEqualTo(ahora.plusDays(15));
            assertThat(ActividadReglas.fechaLimiteDe(actividad, null)).isEqualTo(ahora.plusDays(15));
        }

        @Test
        @DisplayName("Quitar una prórroga que no existe responde 404")
        void quitarInexistente() {
            assertThatThrownBy(() -> servicio.quitarProrroga(500, 9, titularU)).isInstanceOf(RecursoNoEncontradoException.class);
        }
    }

    @Nested
    @DisplayName("Entregas del estudiante")
    class Entregas {

        @Test
        @DisplayName("Entrega a tiempo: queda «entregada», no tardía, como documento y sin la firma del enlace")
        void entregaATiempo() {
            ActividadResponse r = servicio.entregar(500, entrega(), estU);
            ArgumentCaptor<EntregaActividad> c = ArgumentCaptor.forClass(EntregaActividad.class);
            verify(entregaRepository).save(c.capture());
            assertThat(c.getValue().getEstado()).isEqualTo("entregada");
            assertThat(c.getValue().getEsTardia()).isFalse();
            assertThat(c.getValue().getTipoArchivo()).isEqualTo("documento");
            assertThat(c.getValue().getUrlArchivo()).doesNotContain("?");
            assertThat(r.getMiEntrega()).isNotNull();
        }

        @Test
        @DisplayName("Con el plazo vencido y sin entregas tardías no se recibe (409)")
        void vencidaSinTardia() {
            actividad.setFechaLimite(ahora.minusHours(1));
            assertThatThrownBy(() -> servicio.entregar(500, entrega(), estU))
                    .isInstanceOf(SolicitudInvalidaException.class).hasMessageContaining("no admite entregas tardías");
        }

        @Test
        @DisplayName("Con el plazo vencido y entregas tardías permitidas se recibe marcada como tardía")
        void tardia() {
            actividad.setFechaLimite(ahora.minusHours(1));
            actividad.setPermiteEntregaTardia(true);
            servicio.entregar(500, entrega(), estU);
            verify(entregaRepository).save(argThat(e -> Boolean.TRUE.equals(e.getEsTardia())));
        }

        @Test
        @DisplayName("Con prórroga vigente entrega aunque la fecha general ya pasó")
        void conProrroga() {
            actividad.setFechaLimite(ahora.minusDays(1));
            when(prorrogaRepository.findByActividad_IdAndEstudiante_Id(500, 9))
                    .thenReturn(Optional.of(ProrrogaActividad.builder().actividad(actividad).estudiante(est).docente(titular).fechaLimite(ahora.plusDays(2)).motivo("Calamidad").build()));
            servicio.entregar(500, entrega(), estU);
            verify(entregaRepository).save(argThat(e -> Boolean.FALSE.equals(e.getEsTardia())));
        }

        @Test
        @DisplayName("Una entrega ya calificada no se reemplaza; una devuelta sí, aunque el plazo haya pasado")
        void reentrega() {
            EntregaActividad previa = EntregaActividad.builder().id(900).actividad(actividad).estudiante(est).estado("revisada").calificacion(BigDecimal.ONE).build();
            when(entregaRepository.findByActividad_IdAndEstudiante_Id(500, 9)).thenReturn(Optional.of(previa));
            assertThatThrownBy(() -> servicio.entregar(500, entrega(), estU)).isInstanceOf(SolicitudInvalidaException.class);

            previa.setEstado("devuelta");
            actividad.setFechaLimite(ahora.minusDays(1));
            servicio.entregar(500, entrega(), estU);
            assertThat(previa.getEstado()).isEqualTo("entregada");
            assertThat(previa.getCalificacion()).isNull();
        }

        @Test
        @DisplayName("Una actividad cerrada o un curso en repaso no reciben entregas (409)")
        void cerradaORepaso() {
            actividad.setEstado("cerrada");
            assertThatThrownBy(() -> servicio.entregar(500, entrega(), estU)).isInstanceOf(SolicitudInvalidaException.class).hasMessageContaining("cerrada");
            actividad.setEstado("activa");
            insc.setEstado("completada");
            assertThatThrownBy(() -> servicio.entregar(500, entrega(), estU)).isInstanceOf(SolicitudInvalidaException.class).hasMessageContaining("repaso");
        }

        @Test
        @DisplayName("Con el plazo del curso vencido no hay acceso (403); una actividad inactiva no existe para el estudiante (404)")
        void sinAcceso() {
            insc.setAccesoHasta(ahora.minusDays(1));
            assertThatThrownBy(() -> servicio.entregar(500, entrega(), estU)).isInstanceOf(SinPermisoException.class);
            actividad.setEstado("inactiva");
            assertThatThrownBy(() -> servicio.entregar(500, entrega(), estU)).isInstanceOf(RecursoNoEncontradoException.class);
        }

        @Test
        @DisplayName("Antes de «disponible desde» no se entrega y no se muestran las instrucciones")
        void noDisponible() {
            actividad.setFechaDisponible(ahora.plusDays(1));
            actividad.setInstrucciones("<p>Secreto</p>");
            when(actividadRepository.findByLeccion_Curso_IdAndLeccion_EstadoAndEstadoInOrderByFechaLimiteAscIdAsc(eq(10), eq("activa"), any()))
                    .thenReturn(List.of(actividad));
            ActividadResponse r = servicio.misActividades(estU).get(0);
            assertThat(r.getDisponible()).isFalse();
            assertThat(r.getPuedeEntregar()).isFalse();
            assertThat(r.getInstrucciones()).isNull();
            assertThatThrownBy(() -> servicio.entregar(500, entrega(), estU)).isInstanceOf(SolicitudInvalidaException.class);
        }
    }

    @Nested
    @DisplayName("Calificación")
    class Calificacion {

        private EntregaActividad e;

        @BeforeEach
        void entregaPendiente() {
            e = EntregaActividad.builder().id(900).actividad(actividad).estudiante(est).estado("entregada").build();
            when(entregaRepository.findById(900)).thenReturn(Optional.of(e));
        }

        @Test
        @DisplayName("Aprobada: queda revisada con nota, retroalimentación y revisor, y se avisa al estudiante")
        void aprueba() {
            servicio.calificar(900, new CalificarEntregaRequest("aprobada", new BigDecimal("9.5"), "Muy bien", "Revisa la ortografía"), titularU);
            assertThat(e.getEstado()).isEqualTo("revisada");
            assertThat(e.getCalificacion()).isEqualByComparingTo("9.5");
            assertThat(e.getRevisor()).isSameAs(titular);
            assertThat(e.getSugerencias()).isEqualTo("Revisa la ortografía");
            verify(correoService).avisoCurso(eq("30@biolearn.co"), any(), contains("calificaron"), contains("9.5"));
        }

        @Test
        @DisplayName("Devuelta: la nota es opcional y el estudiante puede volver a entregar")
        void devuelve() {
            servicio.calificar(900, new CalificarEntregaRequest("devuelta", null, "Falta la conclusión", null), titularU);
            assertThat(e.getEstado()).isEqualTo("devuelta");
            assertThat(ActividadReglas.motivoNoEntrega(actividad, insc, null, e, ahora)).isNull();
        }

        @Test
        @DisplayName("La nota no supera el puntaje máximo y es obligatoria al aprobar (400); el invitado no califica (403)")
        void validaciones() {
            assertThatThrownBy(() -> servicio.calificar(900, new CalificarEntregaRequest("aprobada", new BigDecimal("11"), "x", null), titularU))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> servicio.calificar(900, new CalificarEntregaRequest("aprobada", null, "x", null), titularU))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> servicio.calificar(900, new CalificarEntregaRequest("aprobada", BigDecimal.ONE, "x", null), invitadoU))
                    .isInstanceOf(SinPermisoException.class);
        }

        @Test
        @DisplayName("El detalle para el docente incluye a cada estudiante con su fecha límite y el estado de su entrega")
        void seguimiento() {
            when(entregaRepository.findByActividad_IdOrderByFechaEntregaAsc(500)).thenReturn(List.of(e));
            ActividadResponse r = servicio.detalle(500, titularU);
            assertThat(r.getEstudiantes()).singleElement().satisfies(s -> {
                assertThat(s.getEstadoEntrega()).isEqualTo("entregada");
                assertThat(s.getFechaLimite()).isEqualTo(actividad.getFechaLimite());
                assertThat(s.getConProrroga()).isFalse();
            });
            assertThat(r.getEntregas()).hasSize(1);
        }
    }

    @Nested
    @DisplayName("Casos de error y límites (ronda de mejoras, 14/12/2026)")
    class CasosDeError {

        @Test
        @DisplayName("No se crean actividades en una lección archivada, sin nombre o con un tipo inventado")
        void crearInvalida() {
            leccion.setEstado("archivada");
            assertThatThrownBy(() -> servicio.crear(100, nueva(), titularU)).isInstanceOf(SolicitudInvalidaException.class);
            leccion.setEstado("activa");
            ActividadRequest sinNombre = nueva(); sinNombre.setNombre("  ");
            assertThatThrownBy(() -> servicio.crear(100, sinNombre, titularU)).isInstanceOf(IllegalArgumentException.class);
            ActividadRequest tipo = nueva(); tipo.setTipo("examen");
            assertThatThrownBy(() -> servicio.crear(100, tipo, titularU)).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("Crear con tipo, puntaje y archivo de referencia propios; sin nombre de archivo usa «Archivo de referencia»")
        void crearCompleta() {
            ActividadRequest r = nueva();
            r.setTipo(" Proyecto "); r.setPuntajeMaximo(new BigDecimal("50"));
            r.setArchivoReferenciaUrl("/api/archivos/guia.pdf?firma=x");
            ActividadResponse res = servicio.crear(100, r, titularU);
            assertThat(res.getTipo()).isEqualTo("proyecto");
            assertThat(res.getPuntajeMaximo()).isEqualByComparingTo("50");
            assertThat(res.getArchivoReferenciaUrl()).isEqualTo("/api/archivos/guia.pdf");
            assertThat(res.getArchivoReferenciaNombre()).isEqualTo("Archivo de referencia");
        }

        @Test
        @DisplayName("Editar: el nombre no puede quedar vacío y un archivo de referencia vacío lo quita")
        void editarNombreYArchivo() {
            assertThatThrownBy(() -> servicio.actualizar(500, ActividadRequest.builder().nombre(" ").build(), titularU))
                    .isInstanceOf(IllegalArgumentException.class);
            actividad.setArchivoReferenciaUrl("/api/archivos/viejo.pdf");
            ActividadResponse res = servicio.actualizar(500, ActividadRequest.builder().descripcion("  ").tipo("ejercicio")
                    .permiteEntregaTardia(true).archivoReferenciaUrl(" ").build(), titularU);
            assertThat(res.getArchivoReferenciaUrl()).isNull();
            assertThat(actividad.getDescripcion()).isNull();
            assertThat(actividad.getTipo()).isEqualTo("ejercicio");
            assertThat(actividad.getPermiteEntregaTardia()).isTrue();
        }

        @Test
        @DisplayName("Editar el puntaje: no puede quedar por debajo de una nota ya puesta; sí se sube")
        void editarPuntaje() {
            when(entregaRepository.findByActividad_IdOrderByFechaEntregaAsc(500)).thenReturn(List.of(
                    EntregaActividad.builder().id(1).estudiante(est).calificacion(new BigDecimal("8")).estado("revisada").build()));
            assertThatThrownBy(() -> servicio.actualizar(500, ActividadRequest.builder().puntajeMaximo(new BigDecimal("5")).build(), titularU))
                    .isInstanceOf(SolicitudInvalidaException.class).hasMessageContaining("nota mayor");
            servicio.actualizar(500, ActividadRequest.builder().puntajeMaximo(new BigDecimal("20")).build(), titularU);
            assertThat(actividad.getPuntajeMaximo()).isEqualByComparingTo("20");
        }

        @Test
        @DisplayName("Editar la fecha límite antes de que los estudiantes vean la actividad: debe ser futura; la disponibilidad no puede pasar el límite")
        void editarFechasAntesDePublicar() {
            actividad.setFechaDisponible(ahora.plusDays(2));
            assertThatThrownBy(() -> servicio.actualizar(500, ActividadRequest.builder().fechaLimite(ahora.minusHours(1)).build(), titularU))
                    .isInstanceOf(IllegalArgumentException.class);
            servicio.actualizar(500, ActividadRequest.builder().fechaLimite(ahora.plusDays(9)).build(), titularU);
            assertThat(actividad.getFechaLimite()).isEqualTo(ahora.plusDays(9));
            assertThatThrownBy(() -> servicio.actualizar(500, ActividadRequest.builder().fechaDisponible(ahora.plusDays(10)).build(), titularU))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("Cambiar el estado solo acepta activa, inactiva o cerrada")
        void estadoInvalido() {
            assertThatThrownBy(() -> servicio.cambiarEstado(500, "borrada", titularU)).isInstanceOf(IllegalArgumentException.class);
            assertThat(servicio.cambiarEstado(500, "Cerrada", titularU).getEstado()).isEqualTo("cerrada");
        }

        @Test
        @DisplayName("Ampliar el plazo: no en una actividad inactiva ni a una fecha anterior; si estaba cerrada, se vuelve a abrir")
        void ampliarPlazoLimites() {
            PlazoActividadRequest r = new PlazoActividadRequest(ahora.plusDays(1), "Paro");
            assertThatThrownBy(() -> servicio.ampliarPlazo(500, r, titularU)).as("antes de la fecha actual").isInstanceOf(SolicitudInvalidaException.class);
            actividad.setEstado("inactiva");
            assertThatThrownBy(() -> servicio.ampliarPlazo(500, new PlazoActividadRequest(ahora.plusDays(10), "Paro"), titularU))
                    .isInstanceOf(SolicitudInvalidaException.class);
            actividad.setEstado("cerrada");
            servicio.ampliarPlazo(500, new PlazoActividadRequest(ahora.plusDays(10), " Paro "), titularU);
            assertThat(actividad.getEstado()).isEqualTo("activa");
        }

        @Test
        @DisplayName("Prórroga: no en una actividad inactiva, no antes de la fecha general y no si la entrega ya está calificada")
        void prorrogaLimites() {
            assertThatThrownBy(() -> servicio.otorgarProrroga(500, new ProrrogaActividadRequest(9, ahora.plusDays(1), "Calamidad"), titularU))
                    .isInstanceOf(SolicitudInvalidaException.class).hasMessageContaining("después de la fecha límite general");
            when(entregaRepository.findByActividad_IdAndEstudiante_Id(500, 9)).thenReturn(Optional.of(EntregaActividad.builder().estado("rechazada").build()));
            assertThatThrownBy(() -> servicio.otorgarProrroga(500, new ProrrogaActividadRequest(9, ahora.plusDays(9), "Calamidad"), titularU))
                    .isInstanceOf(SolicitudInvalidaException.class).hasMessageContaining("calificada");
            actividad.setEstado("inactiva");
            assertThatThrownBy(() -> servicio.otorgarProrroga(500, new ProrrogaActividadRequest(9, ahora.plusDays(9), "Calamidad"), titularU))
                    .isInstanceOf(SolicitudInvalidaException.class).hasMessageContaining("inactiva");
        }

        @Test
        @DisplayName("Quitar una prórroga que no existe responde 404; quitarla en una actividad sin fecha límite avisa sin fecha")
        void quitarProrroga() {
            assertThatThrownBy(() -> servicio.quitarProrroga(500, 9, titularU)).isInstanceOf(RecursoNoEncontradoException.class);
            actividad.setFechaLimite(null);
            when(prorrogaRepository.findByActividad_IdAndEstudiante_Id(500, 9))
                    .thenReturn(Optional.of(ProrrogaActividad.builder().actividad(actividad).estudiante(est).fechaLimite(ahora.plusDays(3)).build()));
            servicio.quitarProrroga(500, 9, titularU);
            verify(prorrogaRepository).delete(any(ProrrogaActividad.class));
        }

        @Test
        @DisplayName("En un curso archivado no se puede modificar nada")
        void cursoArchivado() {
            curso.setEstado("archivado");
            assertThatThrownBy(() -> servicio.crear(100, nueva(), titularU)).isInstanceOf(SolicitudInvalidaException.class);
            assertThatThrownBy(() -> servicio.cambiarEstado(500, "cerrada", titularU)).isInstanceOf(SolicitudInvalidaException.class);
        }

        @Test
        @DisplayName("El estudiante no entrega una actividad inactiva ni de una lección que no está activa")
        void entregarNoVisible() {
            actividad.setEstado("inactiva");
            assertThatThrownBy(() -> servicio.entregar(500, entrega(), estU)).isInstanceOf(RuntimeException.class);
            actividad.setEstado("activa");
            leccion.setEstado("borrador");
            assertThatThrownBy(() -> servicio.entregar(500, entrega(), estU)).isInstanceOf(RuntimeException.class);
        }

        @Test
        @DisplayName("Una entrega en imagen queda como «imagen»")
        void entregaImagen() {
            EntregaActividadRequest r = entrega();
            r.setArchivoUrl("/api/archivos/123e4567-e89b-12d3-a456-426614174000.png");
            ActividadResponse res = servicio.entregar(500, r, estU);
            assertThat(res.getMiEntrega().getTipoArchivo()).isEqualTo("imagen");
        }
    }
}
