package co.biolearn.service.impl;

import co.biolearn.dto.ReporteFinancieroResponse.Columna;
import co.biolearn.dto.ReporteFinancieroResponse.Indicador;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.function.Function;

/** Piezas para armar los reportes: indicadores, columnas «Nombre:tipo», filas, sumas y porcentajes. */
final class ReporteTablas {

    private ReporteTablas() { }

    static <T> BigDecimal suma(Collection<T> xs, Function<T, BigDecimal> f) {
        return xs.stream().map(f).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    static BigDecimal porcentaje(BigDecimal parte, BigDecimal total) {
        return total.signum() == 0 ? BigDecimal.ZERO : parte.divide(total, 4, RoundingMode.HALF_UP);
    }

    static Indicador ind(String etiqueta, Object valor, String formato) {
        return Indicador.builder().etiqueta(etiqueta).valor(valor).formato(formato).build();
    }

    /** Columnas «Nombre:tipo». */
    static List<Columna> cols(String... defs) {
        return Arrays.stream(defs).map(d -> {
            int i = d.lastIndexOf(':');
            return Columna.builder().nombre(d.substring(0, i)).tipo(d.substring(i + 1)).build();
        }).toList();
    }

    static List<Object> fila(Object... vs) { return new ArrayList<>(Arrays.asList(vs)); }

    static String capital(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
}
