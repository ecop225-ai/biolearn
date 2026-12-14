package co.biolearn.e2e;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Locale;
import java.util.Properties;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Contraseñas de las cuentas de prueba que usan las pruebas de Selenium.
 *
 * <p>El repositorio es público, así que las contraseñas no se escriben en el código. Cada prueba las busca, en este orden:
 * <ol>
 *   <li>en una opción de la máquina virtual: {@code -Dbiolearn.admin.clave=...} (VM options de IntelliJ);</li>
 *   <li>en una variable de entorno: {@code BIOLEARN_ADMIN_CLAVE};</li>
 *   <li>en el archivo {@code cuentas-prueba.properties} de la carpeta {@code .biolearn} del usuario
 *       (en Windows, {@code C:\Users\<usuario>\.biolearn\cuentas-prueba.properties}), con líneas como
 *       {@code admin.clave=...}. Ese archivo vive fuera del proyecto y nunca se sube a GitHub.</li>
 * </ol>
 * Si falta alguna, la prueba se omite (no falla) y la consola explica qué agregar.
 */
public final class CuentasPrueba {

    public static final Path ARCHIVO = Paths.get(System.getProperty("user.home"), ".biolearn", "cuentas-prueba.properties");
    private static final Properties LOCALES = cargar();

    private CuentasPrueba() { }

    /** Contraseña de la cuenta de prueba de un rol (admin, docente, estudiante, contador, auditor, noadmin), o null. */
    public static String clave(String rol) {
        String v = System.getProperty("biolearn." + rol + ".clave");
        if (vacia(v)) v = System.getenv("BIOLEARN_" + rol.toUpperCase(Locale.ROOT) + "_CLAVE");
        if (vacia(v)) v = LOCALES.getProperty(rol + ".clave");
        return vacia(v) ? null : v.trim();
    }

    /** Omite la clase de pruebas, con un mensaje claro, si falta la contraseña de alguno de los roles. */
    public static void exigir(String... roles) {
        String faltan = Arrays.stream(roles).filter(r -> clave(r) == null).collect(Collectors.joining(", "));
        assumeTrue(faltan.isEmpty(), "Faltan las contraseñas de prueba de: " + faltan + ". Agrega en " + ARCHIVO
                + " una línea por rol, por ejemplo «" + roles[0] + ".clave=...», o usa -Dbiolearn." + roles[0] + ".clave=...");
    }

    /** Contraseña temporal distinta en cada ejecución (cumple las reglas: 8 o más caracteres, mayúscula y número). */
    public static String temporal() {
        return "Tmp" + (100000 + new java.security.SecureRandom().nextInt(900000)) + "Bl";
    }

    private static boolean vacia(String v) { return v == null || v.isBlank(); }

    private static Properties cargar() {
        Properties p = new Properties();
        if (Files.isRegularFile(ARCHIVO)) {
            try (InputStream in = Files.newInputStream(ARCHIVO)) { p.load(in); } catch (IOException e) { /* se ignora */ }
        }
        return p;
    }
}
