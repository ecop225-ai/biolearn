package co.biolearn.repository;

import co.biolearn.service.CorreoService;
import co.biolearn.service.impl.AccesoCursoServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Integración con MySQL (biolearn_test) de la tarea programada que revisa cada noche los plazos de los cursos.
 * <p>
 * A diferencia de AccesoIntegracionTest, esta prueba no abre una transacción propia: llama a la tarea igual que el
 * programador de Spring (sobre el bean real), con datos guardados de verdad, y los borra al terminar. Así se comprueba
 * que la tarea abre su propia transacción y puede leer el curso y el estudiante de cada inscripción (DEF-050).
 */
@Tag("integracion")
@SpringBootTest
@EnabledIf("baseDisponible")
@DisplayName("Integración MySQL — revisión diaria de los plazos, como la ejecuta el programador de tareas (biolearn_test)")
class RevisionDiariaIntegracionTest {

    static boolean baseDisponible() { return InscripcionIntegracionTest.baseDisponible(); }

    @DynamicPropertySource
    static void baseDePrueba(DynamicPropertyRegistry r) { r.add("spring.datasource.url", InscripcionIntegracionTest::urlPrueba); }

    @Autowired private DataSource dataSource;
    @Autowired private AccesoCursoServiceImpl servicio;
    @MockBean private CorreoService correoService;           // no se envían correos reales

    private JdbcTemplate db;
    private int idArea, idGrado, uEst, idEst, idCurso, idInscripcion;

    private int insertar(String sql, Object... args) {
        db.update(sql, args);
        return db.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
    }

    @BeforeEach
    void datos() {
        db = new JdbcTemplate(dataSource);
        long m = System.nanoTime();
        idArea = insertar("INSERT INTO area_academica (nombre) VALUES (?)", "Área RD " + m);
        idGrado = insertar("INSERT INTO grado (nombre, nivel, orden) VALUES (?, 'secundaria', 9)", "Grado RD " + m);
        uEst = insertar("INSERT INTO usuario (nombre, apellido, nombre_usuario, correo, contrasena, tipo_usuario, estado) VALUES ('Est','RD',?,?,'x','estudiante','activo')",
                "rd" + m, "rd" + m + "@it.co");
        idEst = insertar("INSERT INTO perfil_estudiante (id_usuario, id_grado, id_area) VALUES (?,?,?)", uEst, idGrado, idArea);
        idCurso = insertar("INSERT INTO curso (id_grado, id_area, nombre, descripcion, objetivos, estado) VALUES (?,?,?,'d','o','activo')",
                idGrado, idArea, "Curso RD " + m);
        idInscripcion = insertar("INSERT INTO inscripcion (id_curso, id_estudiante, estado, acceso_desde, acceso_hasta) "
                + "VALUES (?,?,'activa', NOW() - INTERVAL 13 MONTH, NOW() - INTERVAL 1 DAY)", idCurso, idEst);
    }

    @AfterEach
    void limpiar() {
        db.update("DELETE FROM notificacion WHERE id_usuario = ?", uEst);
        db.update("DELETE FROM inscripcion WHERE id_inscripcion = ?", idInscripcion);
        db.update("DELETE FROM curso WHERE id_curso = ?", idCurso);
        db.update("DELETE FROM perfil_estudiante WHERE id_estudiante = ?", idEst);
        db.update("DELETE FROM usuario WHERE id_usuario = ?", uEst);
        db.update("DELETE FROM grado WHERE id_grado = ?", idGrado);
        db.update("DELETE FROM area_academica WHERE id_area = ?", idArea);
    }

    @Test @DisplayName("RD-INT-01 · La tarea nocturna marca como vencida una inscripción con el plazo cumplido y avisa al estudiante")
    void tareaNocturna() {
        assertThatCode(() -> servicio.revisionDiaria()).doesNotThrowAnyException();
        assertThat(db.queryForObject("SELECT estado FROM inscripcion WHERE id_inscripcion = ?", String.class, idInscripcion)).isEqualTo("vencida");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notificacion WHERE id_usuario = ? AND entidad_id = ?", Integer.class, uEst, idInscripcion))
                .isEqualTo(1);
    }
}
