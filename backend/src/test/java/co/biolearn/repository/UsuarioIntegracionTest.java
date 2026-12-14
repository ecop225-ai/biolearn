package co.biolearn.repository;

import co.biolearn.enums.EstadoEstudiante;
import co.biolearn.enums.EstadoPerfilAmplio;
import co.biolearn.enums.EstadoUsuario;
import co.biolearn.enums.RolUsuario;
import co.biolearn.model.Usuario;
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

import static org.assertj.core.api.Assertions.*;

/**
 * Integración con MySQL (biolearn_test) del módulo de Usuarios: un perfil por usuario, cupos de la institución,
 * representante (supervisor) único por institución, código de afiliación y NIT únicos, y protección del historial
 * al intentar borrar usuarios con perfil. Se omite si biolearn_test no está disponible. Cada prueba deshace sus datos.
 */
@Tag("integracion")
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@EnabledIf("baseDisponible")
@DisplayName("Integración MySQL — usuarios: perfiles, cupos, representantes e instituciones (biolearn_test)")
class UsuarioIntegracionTest {

    static boolean baseDisponible() { return InscripcionIntegracionTest.baseDisponible(); }

    @DynamicPropertySource
    static void baseDePrueba(DynamicPropertyRegistry r) { r.add("spring.datasource.url", InscripcionIntegracionTest::urlPrueba); }

    @Autowired private DataSource dataSource;
    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private PerfilEstudianteRepository perfilEstudianteRepository;
    @Autowired private SupervisorInstitucionRepository supervisorRepository;
    @Autowired private InstitucionRepository institucionRepository;
    private JdbcTemplate db;
    private long marca;
    private int idGrado, idArea, idInst;
    private String codigo;

    private int insertar(String sql, Object... args) {
        db.update(sql, args);
        return db.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
    }

    private int usuario(String prefijo, String rol, String estado) {
        return insertar("INSERT INTO usuario (nombre, apellido, nombre_usuario, correo, contrasena, tipo_usuario, estado) VALUES (?,?,?,?,'x',?,?)",
                prefijo, "Prueba", prefijo + marca, prefijo + marca + "@it.co", rol, estado);
    }

    private int estudiante(String prefijo, String estadoPerfil) {
        int u = usuario(prefijo, "estudiante", "activo");
        return insertar("INSERT INTO perfil_estudiante (id_usuario, id_institucion, id_grado, id_area, estado) VALUES (?,?,?,?,?)", u, idInst, idGrado, idArea, estadoPerfil);
    }

    @BeforeEach
    void preparar() {
        db = new JdbcTemplate(dataSource);
        marca = System.nanoTime();
        idArea = insertar("INSERT INTO area_academica (nombre) VALUES (?)", "Área USR " + marca);
        idGrado = insertar("INSERT INTO grado (nombre, nivel, orden) VALUES (?, 'secundaria', 10)", "Grado USR " + marca);
        codigo = Long.toString(marca, 36).toUpperCase().substring(0, 8);
        idInst = insertar("INSERT INTO institucion (nombre, nit, codigo_afiliacion, cupos_contratados) VALUES (?,?,?,30)",
                "Colegio USR " + marca, "9" + (marca % 100000000L), codigo);
    }

    @Test @DisplayName("USR-INT-01: cada usuario tiene como máximo un perfil de estudiante y uno de docente")
    void unPerfilPorUsuario() {
        int u = usuario("doc", "docente", "activo");
        insertar("INSERT INTO perfil_docente (id_usuario) VALUES (?)", u);
        assertThatThrownBy(() -> insertar("INSERT INTO perfil_docente (id_usuario) VALUES (?)", u)).isInstanceOf(DataAccessException.class);
        int e = usuario("est", "estudiante", "activo");
        insertar("INSERT INTO perfil_estudiante (id_usuario, id_grado, id_area) VALUES (?,?,?)", e, idGrado, idArea);
        assertThatThrownBy(() -> insertar("INSERT INTO perfil_estudiante (id_usuario, id_grado, id_area) VALUES (?,?,?)", e, idGrado, idArea))
                .isInstanceOf(DataAccessException.class);
        assertThat(perfilEstudianteRepository.findByUsuario_Id(e)).isPresent();
    }

    @Test @DisplayName("USR-INT-02: los cupos usados de una institución cuentan solo a los estudiantes con perfil activo")
    void cuposUsados() {
        estudiante("e1", "activo");
        estudiante("e2", "activo");
        estudiante("e3", "inactivo");
        estudiante("e4", "egresado");
        assertThat(perfilEstudianteRepository.countByInstitucion_IdAndEstado(idInst, EstadoEstudiante.activo)).isEqualTo(2);
        assertThat(perfilEstudianteRepository.countByInstitucion_IdAndEstado(idInst, EstadoEstudiante.inactivo)).isEqualTo(1);
    }

    @Test @DisplayName("USR-INT-03: un usuario representa a una sola institución y se encuentra al representante activo de cada una")
    void representanteDeLaInstitucion() {
        int s1 = usuario("sup1", "supervisor", "activo");
        int s2 = usuario("sup2", "supervisor", "inactivo");
        insertar("INSERT INTO supervisor_institucion (id_usuario, id_institucion, cargo) VALUES (?,?,'Rector')", s1, idInst);
        insertar("INSERT INTO supervisor_institucion (id_usuario, id_institucion, cargo, estado) VALUES (?,?,'Coordinador','inactivo')", s2, idInst);
        assertThatThrownBy(() -> insertar("INSERT INTO supervisor_institucion (id_usuario, id_institucion) VALUES (?,?)", s1, idInst))
                .as("el mismo usuario dos veces").isInstanceOf(DataAccessException.class);
        assertThat(supervisorRepository.findFirstByInstitucion_IdAndEstado(idInst, EstadoPerfilAmplio.activo)).get()
                .satisfies(x -> assertThat(x.getUsuario().getId()).isEqualTo(s1));
        assertThat(supervisorRepository.existsByInstitucion_IdAndEstadoAndUsuario_IdNot(idInst, EstadoPerfilAmplio.activo, s2))
                .as("al reactivar al segundo, ya hay otro representante activo").isTrue();
        assertThat(supervisorRepository.existsByInstitucion_IdAndEstadoAndUsuario_IdNot(idInst, EstadoPerfilAmplio.activo, s1)).isFalse();
    }

    @Test @DisplayName("USR-INT-04: el código de afiliación y el NIT de la institución no se repiten; el código se busca sin importar mayúsculas")
    void codigoYNitUnicos() {
        assertThat(institucionRepository.findByCodigoAfiliacionIgnoreCase(codigo.toLowerCase())).get()
                .satisfies(i -> assertThat(i.getId()).isEqualTo(idInst));
        String nit = db.queryForObject("SELECT nit FROM institucion WHERE id_institucion = ?", String.class, idInst);
        assertThatThrownBy(() -> insertar("INSERT INTO institucion (nombre, nit, codigo_afiliacion) VALUES ('Otro', ?, 'ZZZZ0001')", nit))
                .as("NIT repetido").isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> insertar("INSERT INTO institucion (nombre, nit, codigo_afiliacion) VALUES ('Otro', '1', ?)", codigo))
                .as("código repetido").isInstanceOf(DataAccessException.class);
        assertThat(institucionRepository.existsByNitAndIdNot(nit, idInst)).isFalse();
    }

    @Test @DisplayName("USR-INT-05: un usuario con perfil no se puede borrar (se conserva su historia); se desactiva cambiando su estado")
    void usuarioConPerfilNoSeBorra() {
        int perfil = estudiante("borrar", "activo");
        int u = db.queryForObject("SELECT id_usuario FROM perfil_estudiante WHERE id_estudiante = ?", Integer.class, perfil);
        assertThatThrownBy(() -> db.update("DELETE FROM usuario WHERE id_usuario = ?", u)).isInstanceOf(DataAccessException.class);
        db.update("UPDATE usuario SET estado = 'inactivo' WHERE id_usuario = ?", u);
        assertThat(usuarioRepository.findByEstado(EstadoUsuario.inactivo)).extracting(Usuario::getId).contains(u);
    }

    @Test @DisplayName("USR-INT-06: la lista de usuarios se filtra por tipo y por estado")
    void filtrosDeLaLista() {
        int d = usuario("fd", "docente", "activo");
        int c = usuario("fc", "contador", "suspendido");
        assertThat(usuarioRepository.findByTipoUsuario(RolUsuario.docente)).extracting(Usuario::getId).contains(d).doesNotContain(c);
        assertThat(usuarioRepository.findByTipoUsuarioAndEstado(RolUsuario.contador, EstadoUsuario.suspendido)).extracting(Usuario::getId).contains(c);
        assertThatThrownBy(() -> usuario("fx", "invitado", "activo")).as("tipo de usuario inventado").isInstanceOf(DataAccessException.class);
    }

    @Test @DisplayName("USR-INT-07: si se borra una institución sin representante, sus estudiantes conservan la cuenta y quedan sin institución")
    void institucionBorrada() {
        int perfil = estudiante("sinst", "activo");
        db.update("DELETE FROM institucion WHERE id_institucion = ?", idInst);
        assertThat(db.queryForObject("SELECT id_institucion FROM perfil_estudiante WHERE id_estudiante = ?", Integer.class, perfil)).isNull();
        assertThat(perfilEstudianteRepository.findById(perfil)).isPresent();
    }
}
