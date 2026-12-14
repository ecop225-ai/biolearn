package co.biolearn.e2e;

import org.junit.jupiter.api.*;
import org.openqa.selenium.*;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.io.File;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Pruebas de extremo a extremo (E2E) con Selenium de «Mi perfil › Cambiar contraseña» (tres casillas,
 * PUT /api/auth/cambiar-password) y del manual de usuario de cada rol («Ayuda · Manual de usuario»).
 *
 * El cambio real se hace con la cuenta del docente de pruebas: pasa a una contraseña temporal, se comprueba que
 * inicia sesión con ella y se devuelve a la original desde la misma pantalla. Si un caso falla a mitad de camino,
 * {@link #restaurarClaveDocente()} la devuelve por la API al terminar.
 */
@Tag("e2e")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DisplayName("E2E Selenium — Mi perfil: cambio de contraseña y manual de usuario")
class CuentaSeleniumTest {

    private static final String URL_AUTH = System.getProperty("biolearn.frontend.url",
            "http://127.0.0.1:5173/prototipo-auth/biolearn_auth_prototipo.html");
    private static final String URL_API = System.getProperty("biolearn.backend.url", "http://localhost:8080");
    private static final String URL_AYUDA = URL_AUTH.replace("prototipo-auth/biolearn_auth_prototipo.html", "ayuda/");
    private static final String[] MANUALES = {"Administrador", "Docente", "Estudiante", "Contador", "Representante"};
    private static final String DOCENTE_USUARIO = System.getProperty("biolearn.docente.usuario", "docente.pruebas@biolearn.co");
    private static final String DOCENTE_CLAVE = CuentasPrueba.clave("docente");
    private static final String ADMIN_USUARIO = System.getProperty("biolearn.admin.usuario", "admin@biolearn.co");
    private static final String ADMIN_CLAVE = CuentasPrueba.clave("admin");
    private static final String CLAVE_TEMPORAL = CuentasPrueba.temporal();   // distinta en cada ejecución
    private static final boolean SIN_VENTANA = Boolean.parseBoolean(System.getProperty("biolearn.headless", "false"));

    private static final Path CARPETA_CAPTURAS = Paths.get("target", "capturas-selenium");
    private static final Duration ESPERA_MAXIMA = Duration.ofSeconds(10);

    private WebDriver driver;
    private WebDriverWait espera;

    @BeforeAll
    static void verificarEntorno() {
        CuentasPrueba.exigir("admin", "docente");
        assumeTrue(responde(URL_AUTH), "Frontend no disponible en " + URL_AUTH);
        assumeTrue(responde(URL_API + "/api/cursos/catalogo"), "Backend no disponible en " + URL_API);
    }

    @BeforeEach
    void abrirNavegador() {
        ChromeOptions opciones = new ChromeOptions();
        opciones.addArguments("--lang=es");
        opciones.addArguments(SIN_VENTANA ? "--window-size=1366,900" : "--start-maximized");
        driver = new ChromeDriver(opciones);
        if (!SIN_VENTANA) driver.manage().window().maximize();
        espera = new WebDriverWait(driver, ESPERA_MAXIMA);
    }

    @AfterEach
    void cerrarNavegador() { if (driver != null) driver.quit(); }

    /** Red de seguridad: si la cuenta del docente quedó con la contraseña temporal, se devuelve a la original. */
    @AfterAll
    static void restaurarClaveDocente() {
        String token = tokenApi(DOCENTE_USUARIO, CLAVE_TEMPORAL);
        if (token == null) return;
        int estado = cambiarClaveApi(token, CLAVE_TEMPORAL, DOCENTE_CLAVE);
        System.out.println("CuentaSeleniumTest: contraseña del docente restaurada por la API (HTTP " + estado + ")");
    }

    // ------------------------------------------------------------------ casos

    @Test @Order(1)
    @DisplayName("CP-CT01: hay un manual publicado por rol y la pantalla de inicio de sesión no lo ofrece (solo dentro de la plataforma)")
    void cpCT01_manualesPorRol() {
        for (String rol : MANUALES) {
            assertThat(codigoHttp(URL_AYUDA + "BioLearn_Manual_" + rol + ".pdf")).as("Manual del " + rol).isEqualTo(200);
        }
        driver.get(URL_AUTH);
        espera.until(ExpectedConditions.visibilityOfElementLocated(By.id("login-user")));
        assertThat(driver.findElements(By.partialLinkText("manual"))).as("Sin enlace al manual antes de ingresar").isEmpty();
        capturar("CP-CT01_login_sin_manual");
    }

    @Test @Order(2)
    @DisplayName("CP-CT02: «Ayuda · Manual de usuario» abre en una pestaña nueva el manual del Administrador")
    void cpCT02_ayudaEnElMenu() {
        iniciarSesion(ADMIN_USUARIO, ADMIN_CLAVE, "biolearn_admin_prototipo.html");
        WebElement ayuda = espera.until(ExpectedConditions.elementToBeClickable(By.id("sb-ayuda")));
        assertThat(ayuda.getText()).contains("Manual de usuario");
        capturar("CP-CT02a_boton_ayuda");
        String original = driver.getWindowHandle();
        clicCentrado(ayuda);
        espera.until(ExpectedConditions.numberOfWindowsToBe(2));
        List<String> ventanas = new ArrayList<>(driver.getWindowHandles());
        ventanas.remove(original);
        driver.switchTo().window(ventanas.get(0));
        espera.until(d -> d.getCurrentUrl().contains("BioLearn_Manual_Administrador.pdf"));
        // Sin captura del PDF: el visor de Chrome no aparece en las capturas de Selenium (sale en negro)
        driver.close();
        driver.switchTo().window(original);
    }

    @Test @Order(3)
    @DisplayName("CP-CT03: Mi perfil muestra las tres casillas y valida la nueva contraseña antes de enviarla")
    void cpCT03_validacionesEnPantalla() {
        abrirMiPerfilDocente(DOCENTE_CLAVE);
        escribirClaves(DOCENTE_CLAVE, "sinmayuscula1", "sinmayuscula1");
        assertThat(driver.findElement(By.id("regla-mayus")).getText()).startsWith("○");
        clicCentrado(driver.findElement(By.id("btn-cambiar-clave")));
        esperarMensajeClave("al menos una mayúscula");
        escribirClaves(DOCENTE_CLAVE, CLAVE_TEMPORAL, CLAVE_TEMPORAL + "x");
        clicCentrado(driver.findElement(By.id("btn-cambiar-clave")));
        esperarMensajeClave("no coinciden");
        capturar("CP-CT03_validaciones");
    }

    @Test @Order(4)
    @DisplayName("CP-CT04: con la contraseña actual equivocada el servidor responde «La contraseña actual no es correcta»")
    void cpCT04_actualIncorrecta() {
        abrirMiPerfilDocente(DOCENTE_CLAVE);
        escribirClaves("Equivocada2026", CLAVE_TEMPORAL, CLAVE_TEMPORAL);
        clicCentrado(driver.findElement(By.id("btn-cambiar-clave")));
        esperarMensajeClave("La contraseña actual no es correcta");
        capturar("CP-CT04_actual_incorrecta");
        assertThat(tokenApi(DOCENTE_USUARIO, DOCENTE_CLAVE)).as("La contraseña original sigue funcionando").isNotNull();
    }

    @Test @Order(5)
    @DisplayName("CP-CT05: cambia la contraseña, ingresa con la nueva (la anterior ya no sirve) y la devuelve a la original")
    void cpCT05_cambioCompleto() {
        abrirMiPerfilDocente(DOCENTE_CLAVE);
        escribirClaves(DOCENTE_CLAVE, CLAVE_TEMPORAL, CLAVE_TEMPORAL);
        espera.until(d -> d.findElement(By.id("regla-coinciden")).getText().startsWith("✓"));
        capturar("CP-CT05a_formulario_completo");
        clicCentrado(driver.findElement(By.id("btn-cambiar-clave")));
        esperarMensajeClave("Tu contraseña se actualizó correctamente");
        assertThat(driver.findElement(By.id("clave-actual")).getAttribute("value")).isEmpty();
        capturar("CP-CT05b_contrasena_actualizada");

        assertThat(tokenApi(DOCENTE_USUARIO, DOCENTE_CLAVE)).as("La contraseña anterior ya no sirve").isNull();
        assertThat(tokenApi(DOCENTE_USUARIO, CLAVE_TEMPORAL)).as("La nueva contraseña sirve").isNotNull();

        // Vuelve a la original desde la misma pantalla, iniciando sesión con la temporal
        driver.manage().deleteAllCookies();
        ((JavascriptExecutor) driver).executeScript("sessionStorage.clear();");
        abrirMiPerfilDocente(CLAVE_TEMPORAL);
        escribirClaves(CLAVE_TEMPORAL, DOCENTE_CLAVE, DOCENTE_CLAVE);
        clicCentrado(driver.findElement(By.id("btn-cambiar-clave")));
        esperarMensajeClave("Tu contraseña se actualizó correctamente");
        assertThat(tokenApi(DOCENTE_USUARIO, DOCENTE_CLAVE)).as("La contraseña original quedó restaurada").isNotNull();
    }

    // ------------------------------------------------------------------ pasos reutilizables

    private void abrirMiPerfilDocente(String clave) {
        iniciarSesion(DOCENTE_USUARIO, clave, "biolearn_docente_prototipo.html");
        clicCentrado(espera.until(ExpectedConditions.elementToBeClickable(
                By.xpath("//button[contains(@class,'sb-item')][.//span[normalize-space()='Mi perfil']]"))));
        espera.until(ExpectedConditions.visibilityOfElementLocated(By.id("clave-actual")));
        assertThat(driver.findElements(By.cssSelector("#clave-actual, #clave-nueva, #clave-repetir"))).hasSize(3);
    }

    private void escribirClaves(String actual, String nueva, String repetir) {
        for (String[] par : new String[][]{{"clave-actual", actual}, {"clave-nueva", nueva}, {"clave-repetir", repetir}}) {
            WebElement campo = driver.findElement(By.id(par[0]));
            campo.clear();
            campo.sendKeys(par[1]);
        }
    }

    private void esperarMensajeClave(String textoParcial) {
        espera.until(d -> d.findElement(By.id("clave-mensaje")).getText().contains(textoParcial));
    }

    private void iniciarSesion(String usuario, String clave, String destino) {
        driver.get(URL_AUTH);
        espera.until(ExpectedConditions.visibilityOfElementLocated(By.id("login-user"))).sendKeys(usuario);
        driver.findElement(By.id("login-pass")).sendKeys(clave);
        espera.until(ExpectedConditions.elementToBeClickable(By.xpath("//button[normalize-space()='Ingresar']"))).click();
        try {
            new WebDriverWait(driver, Duration.ofSeconds(6)).until(ExpectedConditions.urlContains(destino));
        } catch (TimeoutException e) {
            assumeTrue(false, "No se pudo iniciar sesión con " + usuario + "; revisa que la cuenta exista y esté activa.");
        }
    }

    private void clicCentrado(WebElement elemento) {
        ((JavascriptExecutor) driver).executeScript("arguments[0].scrollIntoView({block: 'center', inline: 'nearest'});", elemento);
        espera.until(ExpectedConditions.elementToBeClickable(elemento)).click();
    }

    private void capturar(String nombre) {
        try {
            Files.createDirectories(CARPETA_CAPTURAS);
            File origen = ((TakesScreenshot) driver).getScreenshotAs(OutputType.FILE);
            Files.copy(origen.toPath(), CARPETA_CAPTURAS.resolve(nombre + ".png"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            System.err.println("No se pudo guardar la captura " + nombre + ": " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ API

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static final Pattern TOKEN = Pattern.compile("\"token\"\\s*:\\s*\"([^\"]+)\"");

    /** Token JWT si el usuario y la contraseña son correctos; null si no. */
    private static String tokenApi(String usuario, String clave) {
        try {
            String cuerpo = "{\"usuario\":\"" + usuario + "\",\"contrasena\":\"" + clave + "\"}";
            HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(URL_API + "/api/auth/login"))
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(cuerpo)).build(),
                    HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) return null;
            Matcher m = TOKEN.matcher(r.body());
            return m.find() ? m.group(1) : null;
        } catch (IOException | InterruptedException e) {
            return null;
        }
    }

    private static int cambiarClaveApi(String token, String actual, String nueva) {
        try {
            String cuerpo = "{\"contrasenaActual\":\"" + actual + "\",\"nuevaContrasena\":\"" + nueva + "\",\"confirmarContrasena\":\"" + nueva + "\"}";
            return HTTP.send(HttpRequest.newBuilder(URI.create(URL_API + "/api/auth/cambiar-password"))
                    .header("Content-Type", "application/json").header("Authorization", "Bearer " + token)
                    .PUT(HttpRequest.BodyPublishers.ofString(cuerpo)).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (IOException | InterruptedException e) {
            return -1;
        }
    }

    private static int codigoHttp(String url) {
        try {
            HttpURLConnection conexion = (HttpURLConnection) URI.create(url).toURL().openConnection();
            conexion.setConnectTimeout(3000);
            conexion.setReadTimeout(3000);
            int codigo = conexion.getResponseCode();
            conexion.disconnect();
            return codigo;
        } catch (IOException e) {
            return -1;
        }
    }

    private static boolean responde(String url) {
        return codigoHttp(url) > 0;
    }
}
