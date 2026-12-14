package co.biolearn.service.impl;

import co.biolearn.dto.SolicitudReembolsoRequest;
import co.biolearn.exception.SolicitudInvalidaException;
import co.biolearn.model.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Casos de error y casos límite de las clases que salieron al dividir los servicios de Pagos, Reembolsos y Actividades:
 * reglas sin base de datos y funciones de presentación. Suben la cobertura de caminos (ramas) del paquete de servicios.
 */
@DisplayName("Reglas y presentación: casos de error y límites")
class ReglasYPresentacionTest {

    private static final LocalDateTime AHORA = LocalDateTime.of(2026, 12, 14, 10, 0);

    @Nested @DisplayName("Textos")
    class TextosComunes {
        @Test @DisplayName("vacío, texto o null y solo dígitos")
        void basicos() {
            assertThat(Textos.vacio(null)).isTrue();
            assertThat(Textos.vacio("   ")).isTrue();
            assertThat(Textos.vacio("a")).isFalse();
            assertThat(Textos.textoONull("  ")).isNull();
            assertThat(Textos.textoONull("  hola ")).isEqualTo("hola");
            assertThat(Textos.soloDigitos(null)).isEmpty();
            assertThat(Textos.soloDigitos("300-123 45")).isEqualTo("30012345");
        }

        @Test @DisplayName("normalizar quita tildes y mayúsculas; null queda vacío")
        void normalizar() {
            assertThat(Textos.normalizar(null)).isEmpty();
            assertThat(Textos.normalizar("  Biología CELULAR ")).isEqualTo("biologia celular");
        }

        @Test @DisplayName("rango de fechas: extremos abiertos, fechas fuera y fecha vacía")
        void rango() {
            LocalDate d = LocalDate.of(2026, 12, 1), h = LocalDate.of(2026, 12, 31);
            assertThat(Textos.enRango(AHORA, null, null)).isTrue();
            assertThat(Textos.enRango(AHORA, d, h)).isTrue();
            assertThat(Textos.enRango(AHORA, LocalDate.of(2026, 12, 15), null)).isFalse();
            assertThat(Textos.enRango(AHORA, null, LocalDate.of(2026, 12, 13))).isFalse();
            assertThat(Textos.enRango(null, null, null)).isTrue();
            assertThat(Textos.enRango(null, d, null)).isFalse();
            assertThat(Textos.enRango(null, null, h)).isFalse();
            assertThatCode(() -> Textos.validarRango(null, h)).doesNotThrowAnyException();
            assertThatCode(() -> Textos.validarRango(d, null)).doesNotThrowAnyException();
            assertThatThrownBy(() -> Textos.validarRango(h, d)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested @DisplayName("Reembolsos")
    class Reembolsos {
        private Pago pago(String medio, String estado, LocalDateTime fecha) {
            return Pago.builder().medioPago(medio).estado(estado).fechaPago(fecha).build();
        }

        @Test @DisplayName("pago no reembolsable: ya reembolsado, no aprobado o fuera de plazo; sin fecha de pago no está en plazo")
        void motivosDelPago() {
            LocalDateTime hoy = LocalDateTime.now();
            assertThat(ReembolsoReglas.motivoPagoNoReembolsable(pago("pse", "reembolsado", hoy))).contains("ya fue reembolsado");
            assertThat(ReembolsoReglas.motivoPagoNoReembolsable(pago("pse", "pendiente", hoy))).contains("Solo se reembolsan pagos aprobados");
            assertThat(ReembolsoReglas.motivoPagoNoReembolsable(pago("pse", "aprobado", hoy.minusDays(9)))).contains("plazo");
            assertThat(ReembolsoReglas.motivoPagoNoReembolsable(pago("pse", "aprobado", hoy.minusDays(1)))).isNull();
            assertThat(ReembolsoReglas.enPlazo(pago("pse", "aprobado", null))).isFalse();
            assertThat(ReembolsoReglas.plazo(pago("pse", "aprobado", null))).isNull();
        }

        @Test @DisplayName("aprobación automática: no con la lista vacía ni con avance; sí con avance 0 o sin dato")
        void aprobacionAutomatica() {
            Reembolso vacio = Reembolso.builder().build();
            assertThat(ReembolsoReglas.aprobableAutomaticamente(vacio)).isFalse();
            Reembolso r = Reembolso.builder().build();
            r.getItems().add(ReembolsoInscripcion.builder().avance(BigDecimal.ZERO).build());
            r.getItems().add(ReembolsoInscripcion.builder().avance(null).build());
            assertThat(ReembolsoReglas.aprobableAutomaticamente(r)).isTrue();
            r.getItems().add(ReembolsoInscripcion.builder().avance(new BigDecimal("5")).build());
            assertThat(ReembolsoReglas.aprobableAutomaticamente(r)).isFalse();
        }

        @Test @DisplayName("solo se resuelve una solicitud en estado solicitado")
        void exigirSolicitado() {
            assertThatCode(() -> ReembolsoReglas.exigirSolicitado(Reembolso.builder().build())).doesNotThrowAnyException();
            assertThatThrownBy(() -> ReembolsoReglas.exigirSolicitado(Reembolso.builder().estado("aprobado").build()))
                    .isInstanceOf(SolicitudInvalidaException.class);
        }

        @Test @DisplayName("tarjeta: se devuelve al mismo medio; pedir otro medio es un error")
        void mismoMedio() {
            Reembolso r = Reembolso.builder().build();
            ReembolsoReglas.datosDevolucion(r, pago("wompi_tarjeta", "aprobado", AHORA), new SolicitudReembolsoRequest());
            assertThat(r.getMedioDevolucion()).isEqualTo("mismo_medio");
            SolicitudReembolsoRequest otro = SolicitudReembolsoRequest.builder().medioDevolucion("nequi").build();
            assertThatThrownBy(() -> ReembolsoReglas.datosDevolucion(Reembolso.builder().build(), pago("wompi_tarjeta", "aprobado", AHORA), otro))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("mismo medio");
        }

        @Test @DisplayName("transferencia a cuenta bancaria: reporta juntos todos los datos que faltan")
        void cuentaIncompleta() {
            SolicitudReembolsoRequest req = SolicitudReembolsoRequest.builder().medioDevolucion("cuenta_bancaria")
                    .banco(" ").tipoCuenta("nomina").numeroCuenta("12").titular("").documentoTitular("1").build();
            assertThatThrownBy(() -> ReembolsoReglas.datosDevolucion(Reembolso.builder().build(), pago("transferencia", "aprobado", AHORA), req))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("banco").hasMessageContaining("tipo de cuenta").hasMessageContaining("número de cuenta")
                    .hasMessageContaining("titular").hasMessageContaining("documento");
        }

        @Test @DisplayName("transferencia a cuenta bancaria completa: guarda solo los dígitos")
        void cuentaCompleta() {
            Reembolso r = Reembolso.builder().build();
            SolicitudReembolsoRequest req = SolicitudReembolsoRequest.builder().medioDevolucion(" CUENTA_BANCARIA ")
                    .banco(" Bancolombia ").tipoCuenta("Ahorros").numeroCuenta("123-456-7890").titular(" Ana Ruiz ").documentoTitular("1.020.304").build();
            ReembolsoReglas.datosDevolucion(r, pago("pse", "aprobado", AHORA), req);
            assertThat(r.getMedioDevolucion()).isEqualTo("cuenta_bancaria");
            assertThat(r.getNumeroCuenta()).isEqualTo("1234567890");
            assertThat(r.getDocumentoTitular()).isEqualTo("1020304");
            assertThat(r.getBanco()).isEqualTo("Bancolombia");
        }

        @ParameterizedTest(name = "Nequi «{0}» válido: {1}")
        @CsvSource({"3001234567,true", "300 123 4567,true", "2001234567,false", "30012345,false"})
        @DisplayName("Nequi: 10 dígitos que empiezan por 3")
        void nequi(String telefono, boolean valido) {
            Reembolso r = Reembolso.builder().build();
            SolicitudReembolsoRequest req = SolicitudReembolsoRequest.builder().medioDevolucion("nequi").telefonoNequi(telefono).build();
            if (valido) {
                ReembolsoReglas.datosDevolucion(r, pago("pse", "aprobado", AHORA), req);
                assertThat(r.getTelefonoNequi()).hasSize(10);
            } else {
                assertThatThrownBy(() -> ReembolsoReglas.datosDevolucion(r, pago("pse", "aprobado", AHORA), req))
                        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Nequi");
            }
        }

        @Test @DisplayName("PSE sin medio de devolución: pide elegir cuenta bancaria o Nequi")
        void sinMedio() {
            assertThatThrownBy(() -> ReembolsoReglas.datosDevolucion(Reembolso.builder().build(), pago("pse", "aprobado", AHORA), new SolicitudReembolsoRequest()))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("cuenta_bancaria o nequi");
        }

        @Test @DisplayName("enmascarar: null, vacío, corto y largo")
        void enmascarar() {
            assertThat(ReembolsoPresentacion.enmascarar(null)).isNull();
            assertThat(ReembolsoPresentacion.enmascarar(" ")).isEqualTo(" ");
            assertThat(ReembolsoPresentacion.enmascarar("123")).isEqualTo("••••");
            assertThat(ReembolsoPresentacion.enmascarar("1234567890")).isEqualTo("••••7890");
        }
    }

    @Nested @DisplayName("Actividades")
    class Actividades {
        private Inscripcion insc(String estado) { return Inscripcion.builder().estado(estado).build(); }

        private Actividad actividad(String estado, LocalDateTime limite, boolean tardia) {
            return Actividad.builder().estado(estado).fechaLimite(limite).permiteEntregaTardia(tardia).build();
        }

        @Test @DisplayName("fecha límite: sin prórroga, prórroga sin fecha general, prórroga mayor y menor")
        void fechaLimite() {
            Actividad a = actividad("activa", AHORA, false);
            assertThat(ActividadReglas.fechaLimiteDe(a, null)).isEqualTo(AHORA);
            ProrrogaActividad mayor = ProrrogaActividad.builder().fechaLimite(AHORA.plusDays(3)).build();
            ProrrogaActividad menor = ProrrogaActividad.builder().fechaLimite(AHORA.minusDays(3)).build();
            assertThat(ActividadReglas.fechaLimiteDe(a, mayor)).isEqualTo(AHORA.plusDays(3));
            assertThat(ActividadReglas.fechaLimiteDe(a, menor)).isEqualTo(AHORA);
            assertThat(ActividadReglas.fechaLimiteDe(actividad("activa", null, false), menor)).isEqualTo(AHORA.minusDays(3));
        }

        @Test @DisplayName("no puede entregar: repaso, sin acceso, cerrada, aún no disponible, ya calificada (revisada o rechazada)")
        void motivos() {
            Actividad a = actividad("activa", AHORA.plusDays(1), false);
            assertThat(ActividadReglas.motivoNoEntrega(a, insc("completada"), null, null, AHORA)).contains("repaso");
            assertThat(ActividadReglas.motivoNoEntrega(a, insc("suspendida"), null, null, AHORA)).contains("No tienes acceso");
            assertThat(ActividadReglas.motivoNoEntrega(actividad("cerrada", null, false), insc("activa"), null, null, AHORA)).contains("cerrada");
            Actividad futura = actividad("activa", null, false);
            futura.setFechaDisponible(AHORA.plusDays(2));
            assertThat(ActividadReglas.motivoNoEntrega(futura, insc("activa"), null, null, AHORA)).contains("disponible desde");
            assertThat(ActividadReglas.motivoNoEntrega(a, insc("activa"), null, EntregaActividad.builder().estado("revisada").build(), AHORA)).contains("calificada");
            assertThat(ActividadReglas.motivoNoEntrega(a, insc("activa"), null, EntregaActividad.builder().estado("rechazada").build(), AHORA)).contains("calificada");
        }

        @Test @DisplayName("plazo vencido: bloquea sin entregas tardías; permite si es tardía, si fue devuelta o si no hay fecha límite")
        void plazoVencido() {
            Actividad vencida = actividad("activa", AHORA.minusDays(1), false);
            assertThat(ActividadReglas.motivoNoEntrega(vencida, insc("activa"), null, null, AHORA)).contains("plazo venció");
            assertThat(ActividadReglas.motivoNoEntrega(actividad("activa", AHORA.minusDays(1), true), insc("activa"), null, null, AHORA)).isNull();
            assertThat(ActividadReglas.motivoNoEntrega(vencida, insc("activa"), null, EntregaActividad.builder().estado("devuelta").build(), AHORA)).isNull();
            assertThat(ActividadReglas.motivoNoEntrega(actividad("activa", null, false), insc("activa"), null, null, AHORA)).isNull();
            ProrrogaActividad p = ProrrogaActividad.builder().fechaLimite(AHORA.plusDays(2)).build();
            assertThat(ActividadReglas.motivoNoEntrega(vencida, insc("activa"), p, null, AHORA)).as("con prórroga vigente").isNull();
        }

        @Test @DisplayName("sin firma: null, sin parámetros y con parámetros")
        void sinFirma() {
            assertThat(ActividadPresentacion.sinFirma(null)).isNull();
            assertThat(ActividadPresentacion.sinFirma("/api/archivos/a.pdf")).isEqualTo("/api/archivos/a.pdf");
            assertThat(ActividadPresentacion.sinFirma("/api/archivos/a.pdf?f=1&e=2")).isEqualTo("/api/archivos/a.pdf");
        }
    }

    @Nested @DisplayName("Pagos y reportes")
    class PagosYReportes {
        @Test @DisplayName("pesos: valor nulo se muestra como $0")
        void pesos() {
            assertThat(PagoPresentacion.pesos(null)).isEqualTo("$0");
            assertThat(PagoPresentacion.pesos(new BigDecimal("150000"))).startsWith("$150");
        }

        @Test @DisplayName("porcentaje con total cero, suma con valores nulos y mayúscula inicial de un texto vacío")
        void tablas() {
            assertThat(ReporteTablas.porcentaje(BigDecimal.ONE, BigDecimal.ZERO)).isEqualByComparingTo("0");
            assertThat(ReporteTablas.porcentaje(BigDecimal.ONE, new BigDecimal("4"))).isEqualByComparingTo("0.25");
            assertThat(ReporteTablas.suma(List.of("1", "x"), s -> "x".equals(s) ? null : new BigDecimal(s))).isEqualByComparingTo("1");
            assertThat(ReporteTablas.capital("")).isEmpty();
            assertThat(ReporteTablas.capital("ingresos")).isEqualTo("Ingresos");
        }
    }
}
