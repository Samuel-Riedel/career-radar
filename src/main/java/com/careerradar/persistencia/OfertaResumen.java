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
        boolean importadaDeHoja) {
}
