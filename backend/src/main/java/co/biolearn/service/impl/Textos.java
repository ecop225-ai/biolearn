package co.biolearn.service.impl;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Funciones de texto y fechas que comparten los servicios (antes cada servicio tenía su propia copia).
 * Una sola responsabilidad: preparar y comparar textos y rangos de fechas; no consulta la base de datos.
 */
final class Textos {

    private Textos() { }

    /** true si el texto es null o solo tiene espacios. */
    static boolean vacio(String s) { return s == null || s.isBlank(); }

    /** El texto sin espacios al inicio y al final, o null si está vacío. */
    static String textoONull(String s) { return vacio(s) ? null : s.trim(); }

    /** Solo los dígitos del texto (para cuentas, documentos y teléfonos). */
    static String soloDigitos(String s) { return s == null ? "" : s.replaceAll("\\D", ""); }

    /** Texto para buscar: sin tildes, en minúsculas y sin espacios en los extremos. */
    static String normalizar(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase().trim();
    }

    /** true si la fecha cae entre desde y hasta (incluidos); un extremo null no limita. Sin fecha, solo si no hay filtro. */
    static boolean enRango(LocalDateTime f, LocalDate desde, LocalDate hasta) {
        if (f == null) return desde == null && hasta == null;
        LocalDate d = f.toLocalDate();
        return (desde == null || !d.isBefore(desde)) && (hasta == null || !d.isAfter(hasta));
    }

    /** 400 si la fecha inicial es posterior a la final. */
    static void validarRango(LocalDate desde, LocalDate hasta) {
        if (desde != null && hasta != null && desde.isAfter(hasta)) throw new IllegalArgumentException("La fecha inicial no puede ser posterior a la final");
    }
}
