package co.biolearn.service.impl;

import co.biolearn.dto.*;
import co.biolearn.model.*;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.util.*;

import static co.biolearn.service.impl.PagoServiceImpl.EN_LINEA;
import static co.biolearn.service.impl.PagoServiceImpl.NOMBRES_MEDIO;

/**
 * Cómo se presentan los pagos y las facturas (módulo de Pagos, Fase 1): respuestas de la API, valores en pesos,
 * texto de búsqueda y contenido del correo de la factura. No consulta la base de datos.
 */
final class PagoPresentacion {

    private PagoPresentacion() { }

    static String nombre(Usuario u) { return u.getNombre() + " " + u.getApellido(); }

    static String pesos(BigDecimal v) {
        return "$" + String.format(Locale.forLanguageTag("es-CO"), "%,.0f", v == null ? BigDecimal.ZERO : v);
    }

    static PagoResponse.Item item(Inscripcion i, BigDecimal monto) {
        Curso c = i.getCurso();
        return PagoResponse.Item.builder().idInscripcion(i.getId()).idCurso(c.getId()).curso(c.getNombre()).codigoCurso(c.getCodigo()).monto(monto)
                .renovacion("pendiente_pago".equals(i.getEstado()) && i.getAccesoDesde() != null).build();
    }

    /** Respuesta de un pago; la factura y el comprobante firmado los consulta el servicio. */
    static PagoResponse pago(Pago p, boolean conEstudiante, Optional<Factura> f, String comprobanteFirmado) {
        Usuario u = p.getEstudiante().getUsuario();
        return PagoResponse.builder()
                .id(p.getId()).medio(p.getMedioPago()).medioNombre(NOMBRES_MEDIO.getOrDefault(p.getMedioPago(), p.getMedioPago()))
                .enLinea(EN_LINEA.contains(p.getMedioPago())).estado(p.getEstado()).monto(p.getMonto())
                .creadoEn(p.getCreadoEn()).fechaPago(p.getFechaPago()).referencia(p.getReferenciaExterna()).motivoRechazo(p.getMotivoRechazo())
                .comprobanteUrl(comprobanteFirmado)
                .items(p.getItems().stream().map(x -> item(x.getInscripcion(), x.getMontoAsignado())).toList())
                .idFactura(f.map(Factura::getId).orElse(null)).numeroFactura(f.map(Factura::getNumero).orElse(null))
                .idEstudiante(conEstudiante ? p.getEstudiante().getId() : null)
                .estudiante(conEstudiante ? nombre(u) : null).correo(conEstudiante ? u.getCorreo() : null)
                .resueltoPor(conEstudiante && p.getContador() != null ? nombre(p.getContador().getUsuario()) : null)
                .build();
    }

    static FacturaResponse factura(Factura f) {
        Pago p = f.getPago();
        DatosFacturacion d = f.getDatosFacturacion();
        Usuario u = f.getEstudiante().getUsuario();
        return FacturaResponse.builder()
                .id(f.getId()).numero(f.getNumero()).fechaEmision(f.getFechaEmision()).estado(f.getEstado())
                .razonSocial(d != null ? d.getRazonSocial() : null).nit(d != null ? d.getNit() : null).direccionEmisor(FinanzasServiceImpl.direccionCompleta(d))
                .idEstudiante(f.getEstudiante().getId()).estudiante(nombre(u)).correo(u.getCorreo()).documento(u.getDocIdentidad())
                .descripcion(f.getDescripcion())
                .items(p.getItems().stream().map(x -> item(x.getInscripcion(), x.getMontoAsignado())).toList())
                .montoTotal(f.getMontoTotal()).montoPagado(f.getMontoPagado())
                .idPago(p.getId()).medioNombre(NOMBRES_MEDIO.getOrDefault(p.getMedioPago(), p.getMedioPago())).referencia(p.getReferenciaExterna())
                .enviadaPorCorreo(f.getEnviadaPorCorreo()).enviadaEn(f.getEnviadaEn())
                .build();
    }

    /** Filas HTML (curso y valor) del correo de la factura. */
    static String filasCorreo(Factura f) {
        StringBuilder filas = new StringBuilder();
        f.getPago().getItems().forEach(it -> filas.append("<tr><td style=\"padding:8px;border-bottom:1px solid #E0E2E8\">Inscripción — ")
                .append(HtmlUtils.htmlEscape(it.getInscripcion().getCurso().getNombre()))
                .append("</td><td style=\"padding:8px;border-bottom:1px solid #E0E2E8;text-align:right\">")
                .append(pesos(it.getMontoAsignado())).append("</td></tr>"));
        return filas.toString();
    }

    /** Pie del correo de la factura: emisor, medio de pago y referencia. */
    static String pieCorreo(Factura f) {
        DatosFacturacion d = f.getDatosFacturacion();
        return (d != null ? HtmlUtils.htmlEscape(d.getRazonSocial() + " · NIT " + d.getNit()) + " · " : "")
                + "Medio de pago: " + PagoServiceImpl.NOMBRES_MEDIO.getOrDefault(f.getPago().getMedioPago(), f.getPago().getMedioPago())
                + (f.getPago().getReferenciaExterna() != null ? " · Ref. " + HtmlUtils.htmlEscape(f.getPago().getReferenciaExterna()) : "");
    }

    /** Texto en que busca el contador: estudiante, correo, referencia y cursos del pago. */
    static String textoBusqueda(Pago p) {
        return nombre(p.getEstudiante().getUsuario()) + " " + p.getEstudiante().getUsuario().getCorreo()
                + " " + Objects.toString(p.getReferenciaExterna(), "") + " "
                + String.join(" ", p.getItems().stream().map(x -> x.getInscripcion().getCurso().getNombre()).toList());
    }
}
