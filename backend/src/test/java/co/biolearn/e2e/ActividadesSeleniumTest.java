package co.biolearn.e2e;

import org.junit.jupiter.api.*;
import org.openqa.selenium.*;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.io.File;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Pruebas de extremo a extremo (E2E) con Selenium del módulo de Actividades (migración 012):
 * el docente crea una actividad, el estudiante la entrega con un archivo, el docente la devuelve para corregir,
 * el estudiante la vuelve a entregar y el docente la califica; además, ampliación del plazo para todo el curso,
 * prórroga para un estudiante y cierre de entregas.
 *
 * Cada ejecución prepara por la API un curso gratuito «Curso Selenium A<marca>» con una lección activa, inscribe
 * al estudiante de pruebas y crea una segunda actividad «Actividad Selenium plazos» para los casos de plazos.
 * El selector de archivos del sistema operativo no se puede manejar con Selenium: la prueba hace que el campo de
 * archivo quede dentro de la página y le escribe la ruta de un PDF temporal.
 * Requiere las mismas cuentas de EstudianteSeleniumTest; sin ellas, los casos se omiten.
 */
@Tag("e2e")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DisplayName("E2E Selenium — Actividades: crear, entregar, devolver, calificar, ampliar plazo, prórroga y cierre")
class ActividadesSeleniumTest {

    private static final String URL_AUTH = System.getProperty("biolearn.frontend.url",
            "http://127.0.0.1:5173/prototipo-auth/biolearn_auth_prototipo.html");
    private static final String URL_API = System.getProperty("biolearn.backend.url", "http://localhost:8080");
    private static final String ESTUDIANTE_USUARIO = System.getProperty("biolearn.estudiante.usuario", "estudiante.pruebas@biolearn.co");
    private static final String ESTUDIANTE_CLAVE = System.getProperty("biolearn.estudiante.clave", "Estudiante2026");
    private static final String DOCENTE_USUARIO = System.getProperty("biolearn.docente.usuario", "docente.pruebas@biolearn.co");
    private static final String DOCENTE_CLAVE = System.getProperty("biolearn.docente.clave", "Docente2026");
    private static final String ADMIN_USUARIO = System.getProperty("biolearn.admin.usuario", "admin@biolearn.co");
    private static final String ADMIN_CLAVE = System.getProperty("biolearn.admin.clave", "Admin2026");
    private static final boolean SIN_VENTANA = Boolean.parseBoolean(System.getProperty("biolearn.headless", "false"));

    private static final Path CARPETA_CAPTURAS = Paths.get("target", "capturas-selenium");
    private static final Duration ESPERA_MAXIMA = Duration.ofSeconds(10);
    private static final DateTimeFormatter CAMPO_FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    private static final String ACTIVIDAD = "Taller Selenium de la célula";
    private static final String ACTIVIDAD_PLAZOS = "Actividad Selenium plazos";

    /** Datos de la ejecución: [nombre del curso, id del curso, id de la lección]. Se preparan una vez (el orden importa). */
    private static String[] datos;

    private WebDriver driver;
    private WebDriverWait espera;

    @BeforeAll
    static void verificarEntorno() {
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
        // Los portales vuelven a dibujar la tarjeta al cargar datos: un elemento encontrado un instante antes puede
        // quedar «viejo» (StaleElementReference). La espera lo ignora y vuelve a buscarlo.
        espera = new WebDriverWait(driver, ESPERA_MAXIMA);
        espera.ignoring(StaleElementReferenceException.class);
        // La preparación crea el curso, la lección, la inscripción y una actividad por la API: se le dan hasta 90 segundos
        driver.manage().timeouts().scriptTimeout(Duration.ofSeconds(90));
    }

    @AfterEach
    void cerrarNavegador() { if (driver != null) driver.quit(); }

    // ------------------------------------------------------------------ casos

    @Test @Order(1)
    @DisplayName("CP-ACT01: el docente crea una actividad con instrucciones, fecha límite y puntaje")
    void cpACT01_crearActividad() {
        preparar();
        abrirActividadesDocente();
        clicSeguro(espera.until(ExpectedConditions.elementToBeClickable(By.id("doc-act-nueva"))));
        espera.until(ExpectedConditions.visibilityOfElementLocated(By.id("act-nombre"))).sendKeys(ACTIVIDAD);
        driver.findElement(By.id("act-descripcion")).sendKeys("Identifica las partes de la célula y su función");
        js("rteSetValue('act-instrucciones', arguments[0]);",
                "<p>Dibuja una célula animal y una vegetal.</p><ul><li>Señala el núcleo y la membrana.</li><li>Explica la función de cada parte.</li></ul>");
        ponerFecha("act-fecha-limite", LocalDateTime.now().plusDays(7));
        WebElement puntaje = driver.findElement(By.id("act-puntaje"));
        puntaje.clear(); puntaje.sendKeys("10");
        capturar("CP-ACT01a_formulario_actividad");
        clicSeguro(driver.findElement(By.id("act-guardar")));
        esperarMensaje("Actividad «" + ACTIVIDAD + "» creada");
        WebElement tarjeta = tarjetaDocente(ACTIVIDAD);
        assertThat(tarjeta.getText()).contains("Recibe entregas").contains("Valor: 10 pts").contains("0 entrega(s)");
        js("arguments[0].scrollIntoView({block: 'center'});", tarjetaDocente(ACTIVIDAD));
        capturar("CP-ACT01b_actividad_creada");
    }

    @Test @Order(2)
    @DisplayName("CP-ACT02: el estudiante ve la actividad con sus instrucciones y la entrega con un archivo PDF")
    void cpACT02_entregar() throws IOException {
        preparar();
        abrirActividadesEstudiante();
        WebElement tarjeta = tarjetaEstudiante(ACTIVIDAD);
        assertThat(tarjeta.getText()).contains("Pendiente").contains("Señala el núcleo y la membrana");
        capturarTarjeta(ACTIVIDAD, "CP-ACT02a_actividad_pendiente");
        adjuntarArchivo(ACTIVIDAD, "taller_celula.pdf");
        String id = tarjetaEstudiante(ACTIVIDAD).getAttribute("data-id");
        driver.findElement(By.id("act-comentario-" + id)).sendKeys("Adjunto mi taller de la célula");
        capturar("CP-ACT02b_archivo_listo");
        clicSeguro(driver.findElement(By.id("act-entregar-" + id)));
        esperarMensaje("Actividad entregada");
        espera.until(d -> tarjetaEstudiante(ACTIVIDAD).getText().contains("Entregada · por calificar"));
        assertThat(tarjetaEstudiante(ACTIVIDAD).getText()).contains("taller_celula.pdf");
        capturarTarjeta(ACTIVIDAD, "CP-ACT02c_actividad_entregada");
    }

    @Test @Order(3)
    @DisplayName("CP-ACT03: el docente devuelve la entrega para corregir con retroalimentación")
    void cpACT03_devolver() {
        preparar();
        abrirActividadesDocente();
        WebElement entrega = abrirEntrega(ACTIVIDAD);
        assertThat(entrega.getText()).contains("Adjunto mi taller de la célula").contains("taller_celula.pdf");
        calificar(entrega, "devuelta", "", "Falta explicar la función de la membrana", "Revisa la lectura de la lección");
        esperarMensaje("Entrega devuelta a");
        espera.until(d -> tarjetaDocente(ACTIVIDAD).getText().contains("Devuelta para corregir"));
        capturar("CP-ACT03_entrega_devuelta");
    }

    @Test @Order(4)
    @DisplayName("CP-ACT04: el estudiante ve la retroalimentación y vuelve a entregar")
    void cpACT04_corregirYReentregar() throws IOException {
        preparar();
        abrirActividadesEstudiante();
        WebElement tarjeta = tarjetaEstudiante(ACTIVIDAD);
        assertThat(tarjeta.getText()).contains("Devuelta para corregir").contains("Tu docente te pide corregirla")
                .contains("Falta explicar la función de la membrana");
        capturarTarjeta(ACTIVIDAD, "CP-ACT04a_devuelta_con_retroalimentacion");
        adjuntarArchivo(ACTIVIDAD, "taller_celula_corregido.pdf");
        String id = tarjetaEstudiante(ACTIVIDAD).getAttribute("data-id");
        clicSeguro(driver.findElement(By.id("act-entregar-" + id)));
        esperarMensaje("Actividad entregada");
        espera.until(d -> tarjetaEstudiante(ACTIVIDAD).getText().contains("taller_celula_corregido.pdf"));
        capturarTarjeta(ACTIVIDAD, "CP-ACT04b_entrega_corregida");
    }

    @Test @Order(5)
    @DisplayName("CP-ACT05: el docente califica con nota y el estudiante ve su nota y la retroalimentación")
    void cpACT05_calificar() {
        preparar();
        abrirActividadesDocente();
        WebElement entrega = abrirEntrega(ACTIVIDAD);
        calificar(entrega, "aprobada", "9", "Muy buen trabajo, la explicación quedó completa", "");
        esperarMensaje("Calificación enviada a");
        espera.until(d -> tarjetaDocente(ACTIVIDAD).getText().contains("Calificada con 9 / 10"));
        capturar("CP-ACT05a_calificada_docente");

        js("sessionStorage.clear();");
        abrirActividadesEstudiante();
        WebElement tarjeta = tarjetaEstudiante(ACTIVIDAD);
        assertThat(tarjeta.getText()).contains("Calificada").contains("9 / 10").contains("Muy buen trabajo");
        assertThat(tarjeta.findElements(By.cssSelector(".act-zona-archivo"))).isEmpty();
        capturarTarjeta(ACTIVIDAD, "CP-ACT05b_nota_estudiante");
    }

    @Test @Order(6)
    @DisplayName("CP-ACT06: el docente amplía el plazo para todo el curso con un motivo que queda en el historial")
    void cpACT06_ampliarPlazo() {
        preparar();
        abrirActividadesDocente();
        clicSeguro(tarjetaDocente(ACTIVIDAD_PLAZOS).findElement(By.xpath(".//button[contains(.,'Ampliar plazo')]")));
        espera.until(ExpectedConditions.visibilityOfElementLocated(By.id("plazo-motivo")));
        ponerFecha("plazo-fecha", LocalDateTime.now().plusDays(10));
        driver.findElement(By.id("plazo-motivo")).sendKeys("Paro de transporte en la ciudad");
        capturar("CP-ACT06a_formulario_plazo");
        clicSeguro(driver.findElement(By.id("plazo-guardar")));
        esperarMensaje("Plazo ampliado hasta");
        espera.until(d -> tarjetaDocente(ACTIVIDAD_PLAZOS).getText().contains("Paro de transporte en la ciudad"));
        assertThat(tarjetaDocente(ACTIVIDAD_PLAZOS).getText()).contains("Plazo ampliado");
        capturar("CP-ACT06b_historial_plazo");
    }

    @Test @Order(7)
    @DisplayName("CP-ACT07: el docente da una prórroga a un estudiante y el estudiante la ve con su motivo")
    void cpACT07_prorroga() {
        preparar();
        abrirActividadesDocente();
        clicSeguro(tarjetaDocente(ACTIVIDAD_PLAZOS).findElement(By.xpath(".//button[contains(.,'Prórroga a un estudiante')]")));
        Select estudiante = new Select(espera.until(ExpectedConditions.visibilityOfElementLocated(By.id("pro-estudiante"))));
        espera.until(d -> estudiante.getOptions().size() > 1);
        estudiante.selectByIndex(1);
        ponerFecha("pro-fecha", LocalDateTime.now().plusDays(15));
        driver.findElement(By.id("pro-motivo")).sendKeys("Incapacidad médica");
        capturar("CP-ACT07a_formulario_prorroga");
        clicSeguro(driver.findElement(By.id("pro-guardar")));
        esperarMensaje("Prórroga registrada");
        espera.until(d -> tarjetaDocente(ACTIVIDAD_PLAZOS).getText().contains("Prórroga: Incapacidad médica"));
        capturar("CP-ACT07b_prorroga_docente");

        js("sessionStorage.clear();");
        abrirActividadesEstudiante();
        WebElement aviso = tarjetaEstudiante(ACTIVIDAD_PLAZOS).findElement(By.cssSelector(".act-prorroga"));
        assertThat(aviso.getText()).contains("Tu docente te dio plazo hasta").contains("Incapacidad médica");
        capturarTarjeta(ACTIVIDAD_PLAZOS, "CP-ACT07c_prorroga_estudiante");
    }

    @Test @Order(8)
    @DisplayName("CP-ACT08: el docente cierra las entregas y el estudiante ya no puede entregar")
    void cpACT08_cerrarEntregas() {
        preparar();
        abrirActividadesDocente();
        clicSeguro(tarjetaDocente(ACTIVIDAD_PLAZOS).findElement(By.xpath(".//button[contains(.,'Cerrar entregas')]")));
        clicSeguro(espera.until(ExpectedConditions.elementToBeClickable(By.id("confirm-btn"))));
        esperarMensaje("Entregas cerradas");
        espera.until(d -> tarjetaDocente(ACTIVIDAD_PLAZOS).getText().contains("Cerrada"));
        capturar("CP-ACT08a_entregas_cerradas");

        js("sessionStorage.clear();");
        abrirActividadesEstudiante();
        WebElement tarjeta = tarjetaEstudiante(ACTIVIDAD_PLAZOS);
        assertThat(tarjeta.getText()).contains("Cerrada").contains("La actividad está cerrada; ya no recibe entregas");
        assertThat(tarjeta.findElements(By.cssSelector(".act-zona-archivo"))).isEmpty();
        capturarTarjeta(ACTIVIDAD_PLAZOS, "CP-ACT08b_estudiante_no_puede_entregar");
    }

    // ------------------------------------------------------------------ preparación de datos por la API

    /** El docente crea el curso con una lección activa y la actividad de plazos; el Administrador lo publica; el estudiante se inscribe. */
    private void preparar() {
        if (datos != null) return;
        driver.get(URL_AUTH);
        String marca = marcaCorta();
        String limitePlazos = LocalDateTime.now().plusDays(3).withSecond(0).withNano(0).format(CAMPO_FECHA);
        Object r;
        try {
          r = ((JavascriptExecutor) driver).executeAsyncScript(
            "const [api, marca, au, ac, du, dc, eu, ec, nombreAct, limite] = arguments; const listo = arguments[arguments.length - 1];" +
            "const json = (h) => ({'Content-Type':'application/json', ...(h ? {'Authorization':'Bearer ' + h} : {})});" +
            "const pedir = async (m, ruta, token, cuerpo) => { const x = await fetch(api + ruta, {method: m, headers: json(token), body: cuerpo ? JSON.stringify(cuerpo) : undefined}); const d = await x.json().catch(() => ({})); if (!x.ok) throw new Error(ruta + ' ' + x.status + ' ' + (d.mensaje || '')); return d; };" +
            "const login = async (u, c) => (await pedir('POST', '/api/auth/login', null, {usuario: u, contrasena: c}));" +
            "(async () => { try {" +
            " let A, D, E; try { A = await login(au, ac); D = await login(du, dc); E = await login(eu, ec); } catch (e) { return listo('SIN_CUENTAS ' + e.message); }" +
            " const areas = await pedir('GET', '/api/catalogos/areas'); const grados = await pedir('GET', '/api/catalogos/grados');" +
            " const nombre = 'Curso Selenium A' + marca;" +
            " const c = await pedir('POST', '/api/docente/cursos', D.token, {nombre, idArea: areas[0].id, idGrado: grados[0].id, codigo: 'SA-' + marca, descripcion: 'Curso de prueba de las actividades'});" +
            " const l1 = await pedir('POST', '/api/cursos/' + c.id + '/lecciones', D.token, {nombre: 'Lección Selenium 1'});" +
            " await pedir('POST', '/api/lecciones/' + l1.id + '/materiales', D.token, {nombre: 'Lectura Selenium 1', tipo: 'lectura', contenido: '<p>Texto de la lectura</p>'});" +
            " await pedir('PATCH', '/api/lecciones/' + l1.id + '/estado', D.token, {estado: 'activa'});" +
            " await pedir('PATCH', '/api/cursos/' + c.id + '/estado', A.token, {estado: 'activo'});" +
            " await pedir('POST', '/api/estudiante/inscripciones', E.token, {idCurso: c.id});" +
            " await pedir('POST', '/api/lecciones/' + l1.id + '/actividades', D.token, {nombre: nombreAct, descripcion: 'Actividad para probar el plazo, la prórroga y el cierre', instrucciones: '<p>Resuelve el taller.</p>', tipo: 'tarea', fechaLimite: limite, puntajeMaximo: 10, permiteEntregaTardia: false});" +
            " listo('OK|' + nombre + '|' + c.id + '|' + l1.id);" +
            "} catch (e) { listo('ERROR ' + e.message); } })();",
            URL_API, marca, ADMIN_USUARIO, ADMIN_CLAVE, DOCENTE_USUARIO, DOCENTE_CLAVE, ESTUDIANTE_USUARIO, ESTUDIANTE_CLAVE, ACTIVIDAD_PLAZOS, limitePlazos);
        } catch (ScriptTimeoutException e) {
            throw new AssertionError("El backend no respondió en 90 segundos al preparar los datos. Revisa que esté en ejecución y que "
                    + "MySQL Workbench no tenga una transacción abierta (ejecuta COMMIT o ROLLBACK, o cierra la conexión) que bloquee las tablas.", e);
        }
        String res = String.valueOf(r);
        assumeTrue(!res.startsWith("SIN_CUENTAS"), "Se necesitan las cuentas de Administrador, docente y estudiante de pruebas: " + res);
        assertThat(res).as("Preparación de datos por la API").startsWith("OK|");
        datos = res.substring(3).split("\\|");
    }

    // ------------------------------------------------------------------ pasos del docente

    private void abrirActividadesDocente() {
        iniciarSesion(DOCENTE_USUARIO, DOCENTE_CLAVE, "biolearn_docente_prototipo.html");
        abrirSeccion("Actividades");
        Select curso = new Select(espera.until(ExpectedConditions.visibilityOfElementLocated(By.id("doc-act-curso"))));
        espera.until(d -> curso.getOptions().stream().anyMatch(o -> datos[1].equals(o.getAttribute("value"))));
        curso.selectByValue(datos[1]);
        espera.until(d -> {
            WebElement l = d.findElement(By.id("doc-act-leccion"));
            return l.isEnabled() && new Select(l).getOptions().stream().anyMatch(o -> datos[2].equals(o.getAttribute("value")));
        });
        new Select(driver.findElement(By.id("doc-act-leccion"))).selectByValue(datos[2]);
        espera.until(d -> !d.findElements(By.cssSelector("#doc-act-lista .doc-actividad, #doc-act-lista .empty-state")).isEmpty()
                && !d.findElement(By.id("doc-act-lista")).getText().contains("Selecciona un curso"));
    }

    private WebElement tarjetaDocente(String nombre) {
        return espera.until(ExpectedConditions.visibilityOfElementLocated(
                By.xpath("//*[@id='doc-act-lista']//div[contains(@class,'doc-actividad')][@data-nombre='" + nombre + "']")));
    }

    /**
     * Abre «Ver entregas» de la actividad y devuelve la tarjeta de la (única) entrega.
     * Al pulsar el botón, el portal dibuja la tarjeta dos veces («Cargando...» y luego las entregas), por eso la
     * entrega se busca con una sola ruta desde la página y no desde la tarjeta encontrada antes.
     */
    private WebElement abrirEntrega(String actividad) {
        clicSeguro(tarjetaDocente(actividad).findElement(By.cssSelector(".act-toggle")));
        By entrega = By.xpath("//*[@id='doc-act-lista']//div[contains(@class,'doc-actividad')][@data-nombre='" + actividad + "']"
                + "//div[contains(@class,'act-entrega')][.//textarea[starts-with(@id,'grade-retro-')]]");
        return espera.until(ExpectedConditions.visibilityOfElementLocated(entrega));
    }

    private void calificar(WebElement entrega, String resultado, String nota, String retro, String sugerencias) {
        WebElement campoRetro = entrega.findElement(By.cssSelector("textarea[id^='grade-retro-']"));
        campoRetro.clear(); campoRetro.sendKeys(retro);
        WebElement campoNota = entrega.findElement(By.cssSelector("input[id^='grade-nota-']"));
        campoNota.clear(); if (!nota.isEmpty()) campoNota.sendKeys(nota);
        WebElement campoSug = entrega.findElement(By.cssSelector("textarea[id^='grade-sug-']"));
        campoSug.clear(); if (!sugerencias.isEmpty()) campoSug.sendKeys(sugerencias);
        new Select(entrega.findElement(By.cssSelector("select[id^='grade-estado-']"))).selectByValue(resultado);
        clicSeguro(entrega.findElement(By.xpath(".//button[contains(.,'Calificar y notificar') or contains(.,'Actualizar calificación')]")));
    }

    // ------------------------------------------------------------------ pasos del estudiante

    private void abrirActividadesEstudiante() {
        iniciarSesion(ESTUDIANTE_USUARIO, ESTUDIANTE_CLAVE, "biolearn_estudiante_prototipo.html");
        espera.until(ExpectedConditions.titleIs("BioLearn — Estudiante"));
        abrirSeccion("Actividades");
        espera.until(d -> !d.findElement(By.id("act-est-lista")).getText().contains("Cargando"));
        // Solo las actividades del curso de esta ejecución (el estudiante de pruebas tiene actividades de otras corridas)
        js("ACT_CURSO_FILTRO = arguments[0]; setFiltroActividadGlobal('todas');", datos[1]);
    }

    /** Lleva la tarjeta de la actividad al centro de la pantalla y guarda la captura. */
    private void capturarTarjeta(String nombre, String captura) {
        js("arguments[0].scrollIntoView({block: 'center'});", tarjetaEstudiante(nombre));
        capturar(captura);
    }

    private WebElement tarjetaEstudiante(String nombre) {
        return espera.until(ExpectedConditions.visibilityOfElementLocated(By.xpath(
                "//*[@id='act-est-lista']//div[contains(@class,'est-actividad')][@data-nombre='" + nombre + "'][.//div[contains(.,'" + datos[0] + "')]]")));
    }

    /**
     * El portal crea un campo de archivo y lo «pulsa» para abrir el selector del sistema operativo, que Selenium no maneja.
     * Aquí el campo se deja dentro de la página (id selenium-archivo) y se le escribe la ruta de un PDF temporal.
     */
    private void adjuntarArchivo(String actividad, String nombreArchivo) throws IOException {
        js("if (!window.__seleniumArchivo) { window.__seleniumArchivo = true; const original = HTMLInputElement.prototype.click;" +
           " HTMLInputElement.prototype.click = function () { if (this.type !== 'file') return original.call(this);" +
           " const previo = document.getElementById('selenium-archivo'); if (previo) previo.remove();" +
           " this.id = 'selenium-archivo'; this.style.display = 'block'; document.body.appendChild(this); }; }");
        clicSeguro(tarjetaEstudiante(actividad).findElement(By.cssSelector(".act-zona-archivo")));
        Path pdf = archivoTemporal(nombreArchivo, "%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n".getBytes(StandardCharsets.US_ASCII));
        espera.until(ExpectedConditions.presenceOfElementLocated(By.id("selenium-archivo"))).sendKeys(pdf.toString());
        esperarMensaje("Archivo listo");
        espera.until(d -> tarjetaEstudiante(actividad).getText().contains(nombreArchivo));
    }

    // ------------------------------------------------------------------ pasos reutilizables

    private void iniciarSesion(String usuario, String clave, String destino) {
        driver.get(URL_AUTH);
        espera.until(ExpectedConditions.visibilityOfElementLocated(By.id("login-user"))).sendKeys(usuario);
        driver.findElement(By.id("login-pass")).sendKeys(clave);
        boton("Ingresar").click();
        try {
            new WebDriverWait(driver, Duration.ofSeconds(6)).until(ExpectedConditions.urlContains(destino));
        } catch (TimeoutException e) {
            assumeTrue(false, "No se pudo iniciar sesión con " + usuario + "; revisa que la cuenta exista y esté activa.");
        }
    }

    private void abrirSeccion(String etiqueta) {
        esperarSinMensajes();
        clicCentrado(espera.until(ExpectedConditions.elementToBeClickable(
                By.xpath("//button[contains(@class,'sb-item')][.//span[normalize-space()='" + etiqueta + "']]"))));
    }

    /** Los campos de fecha y hora (datetime-local) no aceptan bien el teclado en todos los idiomas: se les asigna el valor. */
    private void ponerFecha(String id, LocalDateTime fecha) {
        js("document.getElementById(arguments[0]).value = arguments[1];", id, fecha.withSecond(0).withNano(0).format(CAMPO_FECHA));
    }

    private Object js(String codigo, Object... args) {
        return ((JavascriptExecutor) driver).executeScript(codigo, args);
    }

    private Path archivoTemporal(String nombre, byte[] contenido) throws IOException {
        Path carpeta = Files.createTempDirectory("biolearn-selenium");
        Path archivo = carpeta.resolve(nombre);
        Files.write(archivo, contenido);
        return archivo.toAbsolutePath();
    }

    private static String marcaCorta() {
        String m = String.valueOf(System.currentTimeMillis());
        return m.substring(m.length() - 7);
    }

    private WebElement boton(String texto) {
        return espera.until(ExpectedConditions.elementToBeClickable(By.xpath("//button[normalize-space()='" + texto + "']")));
    }

    private WebElement esperarMensaje(String textoParcial) {
        return espera.until(ExpectedConditions.visibilityOfElementLocated(By.xpath(
                "//*[@id='toast-wrap' or @id='toast-cnt-box']/*[contains(normalize-space(.), '" + textoParcial.replace("'", "") + "')]")));
    }

    private void esperarSinMensajes() {
        espera.until(d -> d.findElements(By.cssSelector("#toast-wrap .toast-item, #toast-cnt-box .toast-item")).isEmpty());
    }

    private void clicSeguro(WebElement elemento) {
        esperarSinMensajes();
        clicCentrado(elemento);
    }

    /** Centra el elemento antes de hacer clic: la barra superior es fija y podría recibir el clic. */
    private void clicCentrado(WebElement elemento) {
        js("arguments[0].scrollIntoView({block: 'center', inline: 'nearest'});", elemento);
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

    private static boolean responde(String url) {
        try {
            HttpURLConnection conexion = (HttpURLConnection) URI.create(url).toURL().openConnection();
            conexion.setConnectTimeout(2000);
            conexion.setReadTimeout(2000);
            conexion.getResponseCode();
            conexion.disconnect();
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
