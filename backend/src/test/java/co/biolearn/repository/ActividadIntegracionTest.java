package co.biolearn.repository;

import co.biolearn.model.Actividad;
import co.biolearn.model.CambioPlazoActividad;
import co.biolearn.model.EntregaActividad;
import co.biolearn.model.ProrrogaActividad;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import javax.sql.DataSource;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Integración con MySQL (biolearn_test) del módulo de Actividades: migración 012 (archivo de referencia, estado
 * «devuelta», una entrega por estudiante, prórrogas individuales, historial de ampliaciones de plazo y notificaciones
 * de tipo «actividad») y las consultas que usan los portales del docente y del estudiante. Se omite si biolearn_test
 * no está disponible. Cada prueba deshace sus datos al terminar.
 */
@Tag("integracion")
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@EnabledIf("baseDisponible")
@DisplayName("Integración MySQL — actividades, entregas, prórrogas y plazos (biolearn_test, migración 012)")
class ActividadIntegracionTest {

    static boolean baseDisponible() { return InscripcionIntegracionTest.baseDisponible(); }

    @DynamicPropertySource
    static void baseDePrueba(DynamicPropertyRegistry r) { r.add("spring.datasource.url", InscripcionIntegracionTest::urlPrueba); }

    @Autowired private DataSource dataSource;
    @Autowired private ActividadRepository actividadRepository;
    @Autowired private EntregaActividadRepository entregaRepository;
    @Autowired private ProrrogaActividadRepository prorrogaRepository;
    @Autowired private CambioPlazoActividadRepository cambioPlazoRepository;
    private JdbcTemplate db;
    private int idCurso, idLeccion, idDoc, idEst, idEst2, uEst, idActividad;

    private int insertar(String sql, Object... args) {
        db.update(sql, args);
        return db.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
    }

    private int nuevaActividad(int leccion, String nombre, String estado) {
        return insertar("INSERT INTO actividad (id_leccion, id_docente, nombre, fecha_limite, estado) VALUES (?,?,?, NOW() + INTERVAL 7 DAY, ?)",
                leccion, idDoc, nombre, estado);
    }

    private int nuevaEntrega(int actividad, int estudiante, String estado) {
        return insertar("INSERT INTO entrega_actividad (id_actividad, id_estudiante, nombre_archivo, url_archivo, tipo_archivo, estado) VALUES (?,?,'taller.pdf','/uploads/taller.pdf','documento',?)",
                actividad, estudiante, estado);
    }

    @BeforeEach
    void datosBase() {
        db = new JdbcTemplate(dataSource);
        long m = System.nanoTime();
        int idArea = insertar("INSERT INTO area_academica (nombre) VALUES (?)", "Área ACT " + m);
        int idGrado = insertar("INSERT INTO grado (nombre, nivel, orden) VALUES (?, 'secundaria', 9)", "Grado ACT " + m);
        int uDoc = insertar("INSERT INTO usuario (nombre, apellido, nombre_usuario, correo, contrasena, tipo_usuario, estado) VALUES ('Doc','ACT',?,?,'x','docente','activo')", "dact" + m, "dact" + m + "@it.co");
        idDoc = insertar("INSERT INTO perfil_docente (id_usuario) VALUES (?)", uDoc);
        uEst = insertar("INSERT INTO usuario (nombre, apellido, nombre_usuario, correo, contrasena, tipo_usuario, estado) VALUES ('Est','ACT',?,?,'x','estudiante','activo')", "eact" + m, "eact" + m + "@it.co");
        idEst = insertar("INSERT INTO perfil_estudiante (id_usuario, id_grado, id_area) VALUES (?,?,?)", uEst, idGrado, idArea);
        int uEst2 = insertar("INSERT INTO usuario (nombre, apellido, nombre_usuario, correo, contrasena, tipo_usuario, estado) VALUES ('Est2','ACT',?,?,'x','estudiante','activo')", "e2act" + m, "e2act" + m + "@it.co");
        idEst2 = insertar("INSERT INTO perfil_estudiante (id_usuario, id_grado, id_area) VALUES (?,?,?)", uEst2, idGrado, idArea);
        idCurso = insertar("INSERT INTO curso (id_grado, id_area, nombre, descripcion, objetivos, estado) VALUES (?,?,?,'d','o','activo')", idGrado, idArea, "Curso ACT " + m);
        idLeccion = insertar("INSERT INTO leccion (id_curso, nombre, orden, estado) VALUES (?, 'L1', 1, 'activa')", idCurso);
        idActividad = nuevaActividad(idLeccion, "Taller de la célula", "activa");
    }

    @Test @DisplayName("ACT-INT-01: la actividad guarda su archivo de referencia y los valores por defecto (tarea, 10 puntos, sin entregas tardías)")
    void archivoDeReferencia() {
        db.update("UPDATE actividad SET archivo_referencia_url = '/uploads/guia.pdf', archivo_referencia_nombre = 'guia.pdf' WHERE id_actividad = ?", idActividad);
        Actividad a = actividadRepository.findById(idActividad).orElseThrow();
        assertThat(a.getArchivoReferenciaNombre()).isEqualTo("guia.pdf");
        assertThat(a.getArchivoReferenciaUrl()).isEqualTo("/uploads/guia.pdf");
        assertThat(a.getTipo()).isEqualTo("tarea");
        assertThat(a.getPuntajeMaximo()).isEqualByComparingTo("10");
        assertThat(a.getPermiteEntregaTardia()).isFalse();
    }

    @Test @DisplayName("ACT-INT-02: el estudiante ve solo las actividades activas o cerradas de lecciones activas de su curso")
    void actividadesVisibles() {
        int cerrada = nuevaActividad(idLeccion, "Cerrada", "cerrada");
        int inactiva = nuevaActividad(idLeccion, "Inactiva", "inactiva");
        int borrador = insertar("INSERT INTO leccion (id_curso, nombre, orden, estado) VALUES (?, 'L2', 2, 'borrador')", idCurso);
        int deBorrador = nuevaActividad(borrador, "En lección borrador", "activa");
        List<Integer> visibles = actividadRepository
                .findByLeccion_Curso_IdAndLeccion_EstadoAndEstadoInOrderByFechaLimiteAscIdAsc(idCurso, "activa", List.of("activa", "cerrada"))
                .stream().map(Actividad::getId).toList();
        assertThat(visibles).containsExactly(idActividad, cerrada).doesNotContain(inactiva, deBorrador);
        assertThat(actividadRepository.findByLeccion_IdOrderByFechaLimiteAscIdAsc(idLeccion)).hasSize(3);
    }

    @Test @DisplayName("ACT-INT-03: la entrega acepta el estado «devuelta» con comentario y sugerencias; un estado inventado se rechaza")
    void estadoDevuelta() {
        int e = nuevaEntrega(idActividad, idEst, "entregada");
        db.update("UPDATE entrega_actividad SET estado = 'devuelta', comentario_estudiante = 'Adjunto mi taller', comentario_revisor = 'Falta la membrana', sugerencias = 'Revisa la lectura' WHERE id_entrega = ?", e);
        EntregaActividad en = entregaRepository.findById(e).orElseThrow();
        assertThat(en.getEstado()).isEqualTo("devuelta");
        assertThat(en.getComentarioEstudiante()).isEqualTo("Adjunto mi taller");
        assertThat(en.getSugerencias()).isEqualTo("Revisa la lectura");
        assertThatThrownBy(() -> db.update("UPDATE entrega_actividad SET estado = 'perdida' WHERE id_entrega = ?", e)).isInstanceOf(DataAccessException.class);
    }

    @Test @DisplayName("ACT-INT-04: solo hay una entrega por estudiante y actividad; al volver a entregar se actualiza la misma")
    void unaEntregaPorEstudiante() {
        int e = nuevaEntrega(idActividad, idEst, "devuelta");
        assertThatThrownBy(() -> nuevaEntrega(idActividad, idEst, "entregada")).isInstanceOf(DataAccessException.class);
        db.update("UPDATE entrega_actividad SET nombre_archivo = 'taller_corregido.pdf', estado = 'entregada' WHERE id_entrega = ?", e);
        assertThat(entregaRepository.findByActividad_IdAndEstudiante_Id(idActividad, idEst)).get()
                .extracting(EntregaActividad::getNombreArchivo).isEqualTo("taller_corregido.pdf");
        nuevaEntrega(idActividad, idEst2, "entregada");
        assertThat(entregaRepository.countByActividad_Id(idActividad)).isEqualTo(2);
    }

    @Test @DisplayName("ACT-INT-05: la calificación queda guardada y el conteo por estado separa revisadas de pendientes")
    void calificacionYConteo() {
        int e = nuevaEntrega(idActividad, idEst, "entregada");
        nuevaEntrega(idActividad, idEst2, "entregada");
        db.update("UPDATE entrega_actividad SET estado = 'revisada', calificacion = 9, id_revisor = ?, fecha_revision = NOW() WHERE id_entrega = ?", idDoc, e);
        assertThat(entregaRepository.findById(e).orElseThrow().getCalificacion()).isEqualByComparingTo("9");
        assertThat(entregaRepository.countByActividad_IdAndEstado(idActividad, "revisada")).isEqualTo(1);
        assertThat(entregaRepository.countByActividad_IdAndEstado(idActividad, "entregada")).isEqualTo(1);
        assertThat(entregaRepository.findByEstudiante_IdAndActividad_IdIn(idEst, List.of(idActividad))).hasSize(1);
    }

    @Test @DisplayName("ACT-INT-06: la prórroga es una por estudiante y actividad y no afecta a los demás estudiantes")
    void prorrogaIndividual() {
        insertar("INSERT INTO prorroga_actividad (id_actividad, id_estudiante, id_docente, fecha_limite, motivo) VALUES (?,?,?, NOW() + INTERVAL 15 DAY, 'Incapacidad médica')", idActividad, idEst, idDoc);
        assertThatThrownBy(() -> insertar("INSERT INTO prorroga_actividad (id_actividad, id_estudiante, id_docente, fecha_limite, motivo) VALUES (?,?,?, NOW() + INTERVAL 20 DAY, 'Otra')", idActividad, idEst, idDoc))
                .isInstanceOf(DataAccessException.class);
        assertThat(prorrogaRepository.findByActividad_IdAndEstudiante_Id(idActividad, idEst)).get()
                .extracting(ProrrogaActividad::getMotivo).isEqualTo("Incapacidad médica");
        assertThat(prorrogaRepository.findByActividad_IdAndEstudiante_Id(idActividad, idEst2)).isEmpty();
        assertThat(prorrogaRepository.findByEstudiante_IdAndActividad_IdIn(idEst, List.of(idActividad))).hasSize(1);
    }

    @Test @DisplayName("ACT-INT-07: el historial de ampliaciones de plazo guarda fecha anterior, nueva y motivo, del más reciente al más antiguo")
    void historialDePlazos() {
        insertar("INSERT INTO cambio_plazo_actividad (id_actividad, id_docente, fecha_anterior, fecha_nueva, motivo, cambiado_en) VALUES (?,?, NOW(), NOW() + INTERVAL 7 DAY, 'Paro de transporte', NOW() - INTERVAL 1 DAY)", idActividad, idDoc);
        insertar("INSERT INTO cambio_plazo_actividad (id_actividad, id_docente, fecha_anterior, fecha_nueva, motivo, cambiado_en) VALUES (?,?, NOW() + INTERVAL 7 DAY, NOW() + INTERVAL 10 DAY, 'Falla de conectividad', NOW())", idActividad, idDoc);
        List<CambioPlazoActividad> h = cambioPlazoRepository.findByActividad_IdOrderByCambiadoEnDesc(idActividad);
        assertThat(h).extracting(CambioPlazoActividad::getMotivo).containsExactly("Falla de conectividad", "Paro de transporte");
        assertThat(h.get(1).getFechaAnterior()).isNotNull();
        assertThatThrownBy(() -> insertar("INSERT INTO cambio_plazo_actividad (id_actividad, id_docente, fecha_nueva) VALUES (?,?, NOW())", idActividad, idDoc))
                .as("el motivo es obligatorio").isInstanceOf(DataAccessException.class);
    }

    @Test @DisplayName("ACT-INT-08: una actividad con entregas no se puede borrar (se conservan las notas); sin entregas se borra con sus prórrogas e historial")
    void borradoProtegeLasEntregas() {
        nuevaEntrega(idActividad, idEst, "revisada");
        assertThatThrownBy(() -> db.update("DELETE FROM actividad WHERE id_actividad = ?", idActividad)).isInstanceOf(DataAccessException.class);

        int sinEntregas = nuevaActividad(idLeccion, "Sin entregas", "activa");
        insertar("INSERT INTO prorroga_actividad (id_actividad, id_estudiante, id_docente, fecha_limite, motivo) VALUES (?,?,?, NOW() + INTERVAL 15 DAY, 'Calamidad')", sinEntregas, idEst, idDoc);
        insertar("INSERT INTO cambio_plazo_actividad (id_actividad, id_docente, fecha_nueva, motivo) VALUES (?,?, NOW() + INTERVAL 9 DAY, 'Evento institucional')", sinEntregas, idDoc);
        db.update("DELETE FROM actividad WHERE id_actividad = ?", sinEntregas);
        assertThat(prorrogaRepository.findByActividad_Id(sinEntregas)).isEmpty();
        assertThat(cambioPlazoRepository.findByActividad_IdOrderByCambiadoEnDesc(sinEntregas)).isEmpty();
    }

    @Test @DisplayName("ACT-INT-09: las notificaciones aceptan el tipo «actividad»")
    void notificacionDeActividad() {
        int n = insertar("INSERT INTO notificacion (id_usuario, tipo, entidad_id, titulo) VALUES (?, 'actividad', ?, 'Nueva actividad')", uEst, idActividad);
        assertThat(db.queryForObject("SELECT tipo FROM notificacion WHERE id_notificacion = ?", String.class, n)).isEqualTo("actividad");
    }
}
