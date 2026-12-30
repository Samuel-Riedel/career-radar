package com.careerradar.persistencia;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Una fila de la cola de revisión: lo justo para decidir sin abrir el detalle. */
public record OfertaResumen(
        long id,
        String empresa,
        String tituloPuesto,
        String portalOrigen,
        String urlOferta,
        String perfilAsignado,
        String idioma,
        String cvArchivo,
        String modalidad,
        String ubicacion,
        String nivel,
        BigDecimal horasSemanales,
        String tipoJornada,
        String tipoContrato,
        BigDecimal salarioMin,
        BigDecimal salarioMax,
        boolean salarioExplicito,
        String salarioPeriodoOrigen,
        List<String> tecnologias,
        int scoreCompatibilidad,
        String probabilidadLlamada,
        String canalEnvio,
        String urlAplicacion,
        String borradorPresentacion,
        boolean esVentaEnFrio,
        String estado,
        LocalDateTime fechaDeteccion,
        /** True when it came from Samuel's daily sheet. */
        boolean importadaDeHoja,
        /** Offers the user already applied to that look like this one, the closest match first. */
        List<PreviousApplication> candidaturasPrevias) {

    public OfertaResumen withPreviousApplications(List<PreviousApplication> previous) {
        return new OfertaResumen(id, empresa, tituloPuesto, portalOrigen, urlOferta, perfilAsignado, idioma, cvArchivo, modalidad, ubicacion, nivel,
                horasSemanales, tipoJornada, tipoContrato, salarioMin, salarioMax, salarioExplicito, salarioPeriodoOrigen, tecnologias,
                scoreCompatibilidad, probabilidadLlamada, canalEnvio, urlAplicacion, borradorPresentacion, esVentaEnFrio, estado,
                fechaDeteccion, importadaDeHoja, previous);
    }
}
