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
 * Reglas del reembolso (módulo de Pagos, Fase 2), sin acceso a la base de datos: plazo de 8 días, avance máximo del
 * 20 %, cuándo se aprueba sola una solicitud y qué datos de devolución exige cada medio de pago.
 */
final class ReembolsoReglas {

    private ReembolsoReglas() { }

    static final int DIAS_PLAZO = 8;
    static final BigDecimal AVANCE_MAXIMO = new BigDecimal("20");
    /** Medios que la pasarela devuelve automáticamente al mismo medio. */
    static final Set<String> AL_MISMO_MEDIO = Set.of("wompi_tarjeta", "wompi_nequi");

    /**
     * Aprobación automática: todos los cursos de la solicitud tienen 0 % de avance (el plazo ya se validó).
     * Con avance mayor que 0 y menor que el 20 % la solicitud la revisa un contador.
     */
    static boolean aprobableAutomaticamente(Reembolso r) {
        return !r.getItems().isEmpty() && r.getItems().stream().allMatch(it -> it.getAvance() == null || it.getAvance().signum() == 0);
    }
    static LocalDateTime plazo(Pago p) { return p.getFechaPago() == null ? null : p.getFechaPago().plusDays(DIAS_PLAZO); }
    static boolean enPlazo(Pago p) { return p.getFechaPago() != null && !LocalDateTime.now().isAfter(plazo(p)); }

    /** null si el pago admite reembolsos; si no, el motivo para el estudiante. */
    static String motivoPagoNoReembolsable(Pago pago) {
        if ("reembolsado".equals(pago.getEstado())) return "Este pago ya fue reembolsado por completo";
        if (!"aprobado".equals(pago.getEstado())) return "Solo se reembolsan pagos aprobados (este pago está " + pago.getEstado() + ")";
        if (!enPlazo(pago)) return "El plazo para pedir el reembolso venció: eran " + DIAS_PLAZO + " días desde el pago";
        return null;
    }

    /** Medio y datos de la devolución según el medio de pago. Lanza 400 con todos los datos que faltan. */
    static void datosDevolucion(Reembolso r, Pago pago, SolicitudReembolsoRequest req) {
        String medio = req.getMedioDevolucion() == null ? "" : req.getMedioDevolucion().trim().toLowerCase();
        if (AL_MISMO_MEDIO.contains(pago.getMedioPago())) {
            if (!medio.isEmpty() && !"mismo_medio".equals(medio))
                throw new IllegalArgumentException("Este pago se devuelve al mismo medio con que pagaste (" + ReembolsoPresentacion.medioPagoNombre(pago) + ")");
            r.setMedioDevolucion("mismo_medio");
            return;
        }
        List<String> errores = new ArrayList<>();
        switch (medio) {
            case "cuenta_bancaria" -> {
                if (vacio(req.getBanco()) || req.getBanco().trim().length() > 100) errores.add("Escribe el banco");
                String tipo = req.getTipoCuenta() == null ? "" : req.getTipoCuenta().trim().toLowerCase();
                if (!Set.of("ahorros", "corriente").contains(tipo)) errores.add("El tipo de cuenta debe ser ahorros o corriente");
                String numero = soloDigitos(req.getNumeroCuenta());
                if (numero.length() < 6 || numero.length() > 20) errores.add("El número de cuenta debe tener entre 6 y 20 dígitos");
                if (vacio(req.getTitular()) || req.getTitular().trim().length() > 150) errores.add("Escribe el nombre del titular de la cuenta");
                String doc = soloDigitos(req.getDocumentoTitular());
                if (doc.length() < 5 || doc.length() > 15) errores.add("El documento del titular debe tener entre 5 y 15 dígitos");
                if (errores.isEmpty()) {
                    r.setMedioDevolucion("cuenta_bancaria");
                    r.setBanco(req.getBanco().trim()); r.setTipoCuenta(tipo); r.setNumeroCuenta(numero);
                    r.setTitular(req.getTitular().trim()); r.setDocumentoTitular(doc);
                }
            }
            case "nequi" -> {
                String tel = soloDigitos(req.getTelefonoNequi());
                if (!tel.matches("3\\d{9}")) errores.add("El número Nequi debe tener 10 dígitos y empezar por 3");
                else { r.setMedioDevolucion("nequi"); r.setTelefonoNequi(tel); }
            }
            default -> errores.add("Pagaste por " + ReembolsoPresentacion.medioPagoNombre(pago) + ": indica dónde recibir la devolución (cuenta_bancaria o nequi)");
        }
        if (!errores.isEmpty()) throw new IllegalArgumentException(String.join("; ", errores));
    }
    static void exigirSolicitado(Reembolso r) {
        if (!"solicitado".equals(r.getEstado())) throw new SolicitudInvalidaException("La solicitud de reembolso ya fue resuelta (estado " + r.getEstado() + ")");
    }
}
