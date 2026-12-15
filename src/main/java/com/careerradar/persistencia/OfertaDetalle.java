package com.careerradar.persistencia;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonRawValue;

/** Todo lo de una oferta, con su desglose y su historial de estados. */
public record OfertaDetalle(
        OfertaResumen resumen,
        String urlAplicacion,
        Integer cuentaPortalId,
        String moneda,
        @JsonRawValue String desgloseScore,
        String borradorPresentacion,
        String motivoDescarte,
        LocalDate fechaPublicacion,
        LocalDateTime fechaAplicacion,
        String notasUsuario,
        List<HistorialEstado> historial) {
}
