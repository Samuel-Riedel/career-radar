package com.careerradar.persistencia;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonRawValue;

/** Todo lo de una oferta, con su desglose y su historial de estados. */
public record OfertaDetalle(
        OfertaResumen resumen,
        Integer cuentaPortalId,
        String moneda,
        @JsonRawValue String desgloseScore,
        String motivoDescarte,
        LocalDate fechaPublicacion,
        LocalDateTime fechaAplicacion,
        String notasUsuario,
        List<HistorialEstado> historial) {

    public OfertaDetalle withResumen(OfertaResumen changed) {
        return new OfertaDetalle(changed, cuentaPortalId, moneda, desgloseScore, motivoDescarte, fechaPublicacion, fechaAplicacion,
                notasUsuario, historial);
    }
}
