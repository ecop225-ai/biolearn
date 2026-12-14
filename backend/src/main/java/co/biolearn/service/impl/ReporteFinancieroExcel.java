package co.biolearn.service.impl;

import co.biolearn.dto.ReporteFinancieroResponse;
import co.biolearn.dto.ReporteFinancieroResponse.Columna;
import co.biolearn.dto.ReporteFinancieroResponse.Indicador;
import co.biolearn.dto.ReporteFinancieroResponse.Tabla;
import co.biolearn.service.XlsxWriter;

import java.time.format.DateTimeFormatter;
import java.util.List;

/** Exporta un reporte financiero ya armado a un archivo de Excel (.xlsx). No consulta la base de datos. */
final class ReporteFinancieroExcel {

    private ReporteFinancieroExcel() { }

    /** El reporte en un libro de Excel: hoja «Resumen» con indicadores y tablas, y una hoja por cada detalle. */
    static byte[] excel(ReporteFinancieroResponse r) {
        XlsxWriter x = new XlsxWriter();
        XlsxWriter.Hoja h = x.hoja("Resumen", 36, 22, 20, 20, 16);
        DateTimeFormatter f = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        h.titulo(r.getTitulo() + (r.getRazonSocial() == null ? "" : " — " + r.getRazonSocial()));
        h.nota((r.getNit() == null ? "" : "NIT " + r.getNit() + " · ") + "Período: " + r.getDesde().format(f) + " a " + r.getHasta().format(f));
        h.nota("Generado por " + r.getGeneradoPor() + " el " + r.getGeneradoEn().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
                + " · Motivo: " + r.getMotivo());
        h.vacia().subtitulo("Indicadores");
        for (Indicador i : r.getIndicadores()) h.par(i.getEtiqueta(), i.getValor(), tipo(i.getFormato()));
        for (Tabla t : r.getTablas()) {
            if (t.isDetalle()) continue;
            h.vacia().subtitulo(t.getTitulo());
            escribirTabla(h, t);
        }
        for (Tabla t : r.getTablas()) {
            if (!t.isDetalle()) continue;
            XlsxWriter.Hoja d = x.hoja(t.getTitulo(), anchos(t));
            d.titulo(t.getTitulo() + " — " + r.getDesde().format(f) + " a " + r.getHasta().format(f));
            escribirTabla(d, t);
        }
        return x.bytes();
    }

    static void escribirTabla(XlsxWriter.Hoja h, Tabla t) {
        List<XlsxWriter.Tipo> tipos = t.getColumnas().stream().map(c -> tipo(c.getTipo())).toList();
        h.encabezado(t.getColumnas().stream().map(Columna::getNombre).toList());
        t.getFilas().forEach(fl -> h.fila(fl, tipos));
        if (t.getFilas().isEmpty()) h.nota("Sin movimientos en el período.");
        if (t.getTotal() != null) h.total(t.getTotal(), tipos);
        if (t.getNota() != null) h.nota(t.getNota());
    }

    static double[] anchos(Tabla t) {
        double[] a = new double[t.getColumnas().size()];
        for (int i = 0; i < a.length; i++) {
            Columna c = t.getColumnas().get(i);
            int max = c.getNombre().length();
            for (List<Object> fl : t.getFilas()) {
                Object v = fl.get(i);
                if (v instanceof String s) max = Math.max(max, s.length());
            }
            a[i] = switch (c.getTipo()) {
                case "fecha" -> 17;
                case "moneda" -> 15;
                case "numero", "porcentaje" -> Math.max(11, max + 2);
                default -> Math.min(48, Math.max(12, max + 2));
            };
        }
        return a;
    }

    static XlsxWriter.Tipo tipo(String t) {
        return switch (t == null ? "texto" : t) {
            case "moneda" -> XlsxWriter.Tipo.MONEDA;
            case "numero" -> XlsxWriter.Tipo.NUMERO;
            case "porcentaje" -> XlsxWriter.Tipo.PORCENTAJE;
            case "fecha" -> XlsxWriter.Tipo.FECHA;
            default -> XlsxWriter.Tipo.TEXTO;
        };
    }
}
