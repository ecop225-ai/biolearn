package co.biolearn.service.impl;

import co.biolearn.dto.*;
import co.biolearn.exception.SolicitudInvalidaException;
import co.biolearn.model.*;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

import static co.biolearn.service.impl.Textos.*;

/**
 * Cómo se presenta un reembolso: respuestas de la API (con la cuenta completa o enmascarada según quién consulta),
 * textos del destino de la devolución y el contenido del correo de la nota crédito. No consulta la base de datos.
 */
final class ReembolsoPresentacion {

    private ReembolsoPresentacion() { }

    /** Qué tanto se muestra de la cuenta de devolución. */
    enum Vista { ESTUDIANTE, COMPLETA, ENMASCARADA }

    static final Map<String, String> NOMBRES_DEVOLUCION = Map.of(
            "mismo_medio", "Mismo medio de pago", "cuenta_bancaria", "Cuenta bancaria", "nequi", "Nequi");

    static String medioPagoNombre(Pago p) { return PagoServiceImpl.NOMBRES_MEDIO.getOrDefault(p.getMedioPago(), p.getMedioPago()); }

    /**
     * Destino de la devolución para lo que lee el estudiante (nota crédito, notificaciones y correos): siempre con el
     * número enmascarado (••••7890). El número completo solo lo ve, en la API, el contador que hace la devolución.
     */
    static String destino(Reembolso r) {
        return switch (r.getMedioDevolucion()) {
            case "cuenta_bancaria" -> "la cuenta de " + r.getTipoCuenta() + " " + enmascarar(r.getNumeroCuenta()) + " de " + r.getBanco();
            case "nequi" -> "Nequi " + enmascarar(r.getTelefonoNequi());
            default -> "tu " + medioPagoNombre(r.getPago());
        };
    }

    /** El destino con su preposición: «a la cuenta de ahorros ••••7890 de Bancolombia», «al Nequi ••••4567», «a tu Tarjeta». */
    static String aDestino(Reembolso r) {
        return ("nequi".equals(r.getMedioDevolucion()) ? "al " : "a ") + destino(r);
    }

    /** ••••5678: solo los 4 últimos dígitos. */
    static String enmascarar(String s) {
        if (s == null || s.isBlank()) return s;
        return s.length() <= 4 ? "••••" : "••••" + s.substring(s.length() - 4);
    }

    static String textoBusqueda(Reembolso r) {
        Usuario u = r.getPago().getEstudiante().getUsuario();
        return u.getNombre() + " " + u.getApellido() + " " + u.getCorreo() + " "
                + String.join(" ", r.getItems().stream().map(it -> it.getPagoInscripcion().getInscripcion().getCurso().getNombre()).toList());
    }

    static ReembolsoResponse.Item item(ReembolsoInscripcion it) {
        Curso c = it.getPagoInscripcion().getInscripcion().getCurso();
        return ReembolsoResponse.Item.builder().idInscripcion(it.getPagoInscripcion().getInscripcion().getId()).idCurso(c.getId())
                .curso(c.getNombre()).codigoCurso(c.getCodigo()).monto(it.getMonto()).avance(it.getAvance()).build();
    }

    /** Respuesta de un reembolso; la factura, la nota y el comprobante firmado los consulta el servicio. */
    static ReembolsoResponse reembolso(Reembolso r, Vista vista, Optional<Factura> f, Optional<NotaCredito> n, String comprobanteFirmado) {
        Pago p = r.getPago();
        boolean completo = vista == Vista.COMPLETA;
        Usuario u = p.getEstudiante().getUsuario();
        boolean conEstudiante = vista != Vista.ESTUDIANTE;
        return ReembolsoResponse.builder()
                .id(r.getId()).idPago(p.getId()).medioPago(p.getMedioPago()).medioPagoNombre(medioPagoNombre(p))
                .referenciaPago(p.getReferenciaExterna()).fechaPago(p.getFechaPago())
                .estado(r.getEstado()).motivo(r.getMotivo()).monto(r.getMonto())
                .items(r.getItems().stream().map(ReembolsoPresentacion::item).toList())
                .medioDevolucion(r.getMedioDevolucion())
                .medioDevolucionNombre("mismo_medio".equals(r.getMedioDevolucion()) ? "Mismo medio (" + medioPagoNombre(p) + ")" : NOMBRES_DEVOLUCION.get(r.getMedioDevolucion()))
                .banco(r.getBanco()).tipoCuenta(r.getTipoCuenta())
                .numeroCuenta(completo ? r.getNumeroCuenta() : enmascarar(r.getNumeroCuenta()))
                .titular(r.getTitular())
                .documentoTitular(completo ? r.getDocumentoTitular() : enmascarar(r.getDocumentoTitular()))
                .telefonoNequi(completo ? r.getTelefonoNequi() : enmascarar(r.getTelefonoNequi()))
                .solicitadoEn(r.getSolicitadoEn()).resueltoEn(r.getResueltoEn()).justificacion(r.getJustificacion())
                .referenciaDevolucion(r.getReferenciaDevolucion())
                .comprobanteDevolucionUrl(comprobanteFirmado)
                .devueltoEn(r.getDevueltoEn())
                .idFactura(f.map(Factura::getId).orElse(null)).numeroFactura(f.map(Factura::getNumero).orElse(null))
                .idNotaCredito(n.map(NotaCredito::getId).orElse(null)).numeroNotaCredito(n.map(NotaCredito::getNumero).orElse(null))
                .idEstudiante(conEstudiante ? p.getEstudiante().getId() : null)
                .estudiante(conEstudiante ? u.getNombre() + " " + u.getApellido() : null)
                .correo(conEstudiante ? u.getCorreo() : null)
                .resueltoPor(conEstudiante && r.getContador() != null ? r.getContador().getUsuario().getNombre() + " " + r.getContador().getUsuario().getApellido()
                        : conEstudiante && Boolean.TRUE.equals(r.getAprobacionAutomatica()) ? "Aprobación automática" : null)
                .aprobacionAutomatica(Boolean.TRUE.equals(r.getAprobacionAutomatica()))
                .build();
    }

    static NotaCreditoResponse notaCredito(NotaCredito n) {
        DatosFacturacion d = n.getDatosFacturacion();
        Usuario u = n.getEstudiante().getUsuario();
        Reembolso r = n.getReembolso();
        return NotaCreditoResponse.builder()
                .id(n.getId()).numero(n.getNumero()).fechaEmision(n.getFechaEmision())
                .razonSocial(d != null ? d.getRazonSocial() : null).nit(d != null ? d.getNit() : null).direccionEmisor(FinanzasServiceImpl.direccionCompleta(d))
                .idFactura(n.getFactura().getId()).numeroFactura(n.getFactura().getNumero()).fechaFactura(n.getFactura().getFechaEmision())
                .idEstudiante(n.getEstudiante().getId()).estudiante(u.getNombre() + " " + u.getApellido()).correo(u.getCorreo()).documento(u.getDocIdentidad())
                .motivo(n.getMotivo())
                .items(r.getItems().stream().map(ReembolsoPresentacion::item).toList())
                .montoTotal(n.getMontoTotal()).idReembolso(r.getId())
                .medioDevolucionNombre(destino(r))
                .enviadaPorCorreo(n.getEnviadaPorCorreo()).enviadaEn(n.getEnviadaEn())
                .build();
    }

    /** Filas HTML (curso y valor) del correo de la nota crédito. */
    static String filasCorreo(Reembolso r) {
        StringBuilder filas = new StringBuilder();
        r.getItems().forEach(it -> filas.append("<tr><td style=\"padding:8px;border-bottom:1px solid #E0E2E8\">")
                .append(HtmlUtils.htmlEscape(it.getPagoInscripcion().getInscripcion().getCurso().getNombre()))
                .append("</td><td style=\"padding:8px;border-bottom:1px solid #E0E2E8;text-align:right\">")
                .append(PagoPresentacion.pesos(it.getMonto())).append("</td></tr>"));
        return filas.toString();
    }

    /** Pie del correo de la nota crédito: emisor y cómo se devuelve el dinero. */
    static String pieCorreo(NotaCredito n) {
        Reembolso r = n.getReembolso();
        DatosFacturacion d = n.getDatosFacturacion();
        String devolucion = "devuelto".equals(r.getEstado())
                ? "Devolución: " + HtmlUtils.htmlEscape(destino(r)) + (r.getReferenciaDevolucion() != null ? " · Ref. " + HtmlUtils.htmlEscape(r.getReferenciaDevolucion()) : "")
                : "Te devolveremos el dinero " + HtmlUtils.htmlEscape(aDestino(r)) + "; te avisaremos cuando lo hagamos";
        return (d != null ? HtmlUtils.htmlEscape(d.getRazonSocial() + " · NIT " + d.getNit()) + " · " : "") + devolucion;
    }
}
