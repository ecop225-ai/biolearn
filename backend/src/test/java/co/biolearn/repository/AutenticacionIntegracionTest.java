package co.biolearn.repository;

import co.biolearn.enums.EstadoToken;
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
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.*;

/**
 * Integración con MySQL (biolearn_test) del módulo de Autenticación: correo y usuario únicos, contraseña guardada como
 * hash BCrypt, estado inicial de la cuenta, códigos de activación y de recuperación de contraseña, códigos de un solo
 * uso y registro de accesos. Se omite si biolearn_test no está disponible. Cada prueba deshace sus datos al terminar.
 */
@Tag("integracion")
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@EnabledIf("baseDisponible")
@DisplayName("Integración MySQL — autenticación: cuentas, contraseñas, activación, recuperación y accesos (biolearn_test)")
class AutenticacionIntegracionTest {

    static boolean baseDisponible() { return InscripcionIntegracionTest.baseDisponible(); }

    @DynamicPropertySource
    static void baseDePrueba(DynamicPropertyRegistry r) { r.add("spring.datasource.url", InscripcionIntegracionTest::urlPrueba); }

    @Autowired private DataSource dataSource;
    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private VerificacionCuentaRepository verificacionRepository;
    @Autowired private RecuperacionContrasenaRepository recuperacionRepository;
    private JdbcTemplate db;
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();
    private long marca;

    private int insertar(String sql, Object... args) {
        db.update(sql, args);
        return db.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
    }

    /** Usuario nuevo sin estado explícito (la base pone el valor por defecto). */
    private int nuevoUsuario(String prefijo, String rol, String hash) {
        return insertar("INSERT INTO usuario (nombre, apellido, nombre_usuario, correo, contrasena, tipo_usuario) VALUES ('Ana','Prueba',?,?,?,?)",
                prefijo + marca, prefijo + marca + "@it.co", hash, rol);
    }

    @BeforeEach
    void preparar() {
        db = new JdbcTemplate(dataSource);
        marca = System.nanoTime();
    }

    @Test @DisplayName("AUT-INT-01: el correo y el nombre de usuario no se repiten; el inicio de sesión encuentra la cuenta por cualquiera de los dos")
    void correoYUsuarioUnicos() {
        nuevoUsuario("ana", "estudiante", "x");
        assertThatThrownBy(() -> insertar("INSERT INTO usuario (nombre, apellido, nombre_usuario, correo, contrasena, tipo_usuario) VALUES ('B','C',?,?,'x','docente')",
                "otro" + marca, "ana" + marca + "@it.co")).as("correo repetido").isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> insertar("INSERT INTO usuario (nombre, apellido, nombre_usuario, correo, contrasena, tipo_usuario) VALUES ('B','C',?,?,'x','docente')",
                "ana" + marca, "otro" + marca + "@it.co")).as("usuario repetido").isInstanceOf(DataAccessException.class);
        assertThat(usuarioRepository.findByCorreoOrNombreUsuario("ana" + marca + "@it.co", "ana" + marca + "@it.co")).isPresent();
        assertThat(usuarioRepository.findByCorreoOrNombreUsuario("ana" + marca, "ana" + marca)).isPresent();
        assertThat(usuarioRepository.existsByCorreo("ana" + marca + "@it.co")).isTrue();
        assertThat(usuarioRepository.existsByNombreUsuario("noexiste" + marca)).isFalse();
    }

    @Test @DisplayName("AUT-INT-02: la contraseña se guarda como hash BCrypt completo (60 caracteres) y nunca como texto")
    void contrasenaComoHash() {
        String hash = bcrypt.encode("MiClaveSegura9");
        int id = nuevoUsuario("hash", "docente", hash);
        String guardada = db.queryForObject("SELECT contrasena FROM usuario WHERE id_usuario = ?", String.class, id);
        assertThat(guardada).hasSize(60).startsWith("$2").isNotEqualTo("MiClaveSegura9");
        assertThat(bcrypt.matches("MiClaveSegura9", guardada)).isTrue();
        assertThat(bcrypt.matches("OtraClave9", guardada)).isFalse();
    }

    @Test @DisplayName("AUT-INT-03: una cuenta nueva queda pendiente hasta activarla; un estado inventado se rechaza")
    void estadoInicialPendiente() {
        int id = nuevoUsuario("pend", "estudiante", "x");
        Usuario u = usuarioRepository.findById(id).orElseThrow();
        assertThat(u.getEstado()).isEqualTo(EstadoUsuario.pendiente);
        assertThat(usuarioRepository.findByTipoUsuarioAndEstado(RolUsuario.estudiante, EstadoUsuario.pendiente)).extracting(Usuario::getId).contains(id);
        assertThatThrownBy(() -> db.update("UPDATE usuario SET estado = 'bloqueado' WHERE id_usuario = ?", id)).isInstanceOf(DataAccessException.class);
        db.update("UPDATE usuario SET estado = 'activo' WHERE id_usuario = ?", id);
        assertThat(usuarioRepository.findByTipoUsuarioAndEstado(RolUsuario.estudiante, EstadoUsuario.activo)).extracting(Usuario::getId).contains(id);
    }

    @Test @DisplayName("AUT-INT-04: el código de activación es único y se buscan solo los pendientes de cada usuario")
    void codigosDeActivacion() {
        int id = nuevoUsuario("act", "estudiante", "x");
        String t1 = "tok-a-" + marca, t2 = "tok-b-" + marca;
        insertar("INSERT INTO verificacion_cuenta (id_usuario, token, expira_en) VALUES (?, ?, NOW() + INTERVAL 1 DAY)", id, t1);
        insertar("INSERT INTO verificacion_cuenta (id_usuario, token, tipo, estado, expira_en, usado_en) VALUES (?, ?, 'cambio_correo', 'usado', NOW(), NOW())", id, t2);
        assertThatThrownBy(() -> insertar("INSERT INTO verificacion_cuenta (id_usuario, token, expira_en) VALUES (?, ?, NOW())", id, t1))
                .as("el mismo código dos veces").isInstanceOf(DataAccessException.class);
        assertThat(verificacionRepository.findByToken(t1)).isPresent();
        assertThat(verificacionRepository.findByUsuario_IdAndEstado(id, EstadoToken.pendiente)).hasSize(1)
                .allSatisfy(v -> assertThat(v.getToken()).isEqualTo(t1));
    }

    @Test @DisplayName("AUT-INT-05: el código para recuperar la contraseña es único, se encuentra por su valor y solo admite pendiente, usado o expirado")
    void codigosDeRecuperacion() {
        int id = nuevoUsuario("rec", "docente", "x");
        String t = "rec-" + marca;
        int r = insertar("INSERT INTO recuperacion_contrasena (id_usuario, token, ip_solicitud, expira_en) VALUES (?, ?, '127.0.0.1', NOW() + INTERVAL 30 MINUTE)", id, t);
        assertThat(recuperacionRepository.findByToken(t)).get().satisfies(x -> {
            assertThat(x.getEstado()).isEqualTo(EstadoToken.pendiente);
            assertThat(x.getUsuario().getId()).isEqualTo(id);
        });
        assertThatThrownBy(() -> insertar("INSERT INTO recuperacion_contrasena (id_usuario, token, expira_en) VALUES (?, ?, NOW())", id, t))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> db.update("UPDATE recuperacion_contrasena SET estado = 'reutilizado' WHERE id_recuperacion = ?", r))
                .isInstanceOf(DataAccessException.class);
    }

    @Test @DisplayName("AUT-INT-06: el código de un solo uso tiene exactamente 6 caracteres como máximo")
    void codigoDeUnSoloUso() {
        int id = nuevoUsuario("otp", "admin", "x");
        insertar("INSERT INTO sesion_otp (id_usuario, codigo, expira_en) VALUES (?, '482915', NOW() + INTERVAL 5 MINUTE)", id);
        assertThatThrownBy(() -> insertar("INSERT INTO sesion_otp (id_usuario, codigo, expira_en) VALUES (?, '1234567', NOW())", id))
                .isInstanceOf(DataAccessException.class);
        assertThat(db.queryForObject("SELECT usado FROM sesion_otp WHERE id_usuario = ?", Boolean.class, id)).isFalse();
    }

    @Test @DisplayName("AUT-INT-07: el registro de accesos guarda inicios de sesión fallidos y solo acepta las acciones previstas")
    void registroDeAccesos() {
        int id = nuevoUsuario("hist", "estudiante", "x");
        insertar("INSERT INTO historial_acceso (id_usuario, accion, estado_sesion, ip_origen) VALUES (?, 'fallo_login', 'fallida', '10.0.0.1')", id);
        insertar("INSERT INTO historial_acceso (id_usuario, accion, estado_sesion) VALUES (?, 'login', 'exitosa')", id);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM historial_acceso WHERE id_usuario = ? AND accion = 'fallo_login'", Integer.class, id)).isEqualTo(1);
        assertThatThrownBy(() -> insertar("INSERT INTO historial_acceso (id_usuario, accion, estado_sesion) VALUES (?, 'borrar_cuenta', 'exitosa')", id))
                .isInstanceOf(DataAccessException.class);
    }

    @Test @DisplayName("AUT-INT-08: al borrar una cuenta sin perfil se borran sus códigos y su registro de accesos")
    void borradoEnCascada() {
        int id = nuevoUsuario("casc", "estudiante", "x");
        insertar("INSERT INTO verificacion_cuenta (id_usuario, token, expira_en) VALUES (?, ?, NOW())", id, "casc-v-" + marca);
        insertar("INSERT INTO recuperacion_contrasena (id_usuario, token, expira_en) VALUES (?, ?, NOW())", id, "casc-r-" + marca);
        insertar("INSERT INTO sesion_otp (id_usuario, codigo, expira_en) VALUES (?, '111111', NOW())", id);
        insertar("INSERT INTO historial_acceso (id_usuario, accion, estado_sesion) VALUES (?, 'login', 'exitosa')", id);
        db.update("DELETE FROM usuario WHERE id_usuario = ?", id);
        for (String t : new String[]{"verificacion_cuenta", "recuperacion_contrasena", "sesion_otp", "historial_acceso"})
            assertThat(db.queryForObject("SELECT COUNT(*) FROM " + t + " WHERE id_usuario = ?", Integer.class, id)).as(t).isZero();
    }
}
