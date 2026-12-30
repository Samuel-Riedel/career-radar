package com.careerradar.persistencia;

import java.time.LocalDateTime;

import com.careerradar.analisis.ApplicationMatcher.Match;

/** An offer the user already applied to that looks like the one being shown. */
public record PreviousApplication(long id, String empresa, String tituloPuesto, String portalOrigen, String urlOferta, String estado,
        LocalDateTime fechaAplicacion, Match coincidencia) {

    public PreviousApplication as(Match match) {
        return new PreviousApplication(id, empresa, tituloPuesto, portalOrigen, urlOferta, estado, fechaAplicacion, match);
    }
}
