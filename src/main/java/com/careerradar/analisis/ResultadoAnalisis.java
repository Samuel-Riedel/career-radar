package com.careerradar.analisis;

import java.util.List;
import java.util.Optional;

/**
 * O bien la oferta queda excluida (con sus motivos), o bien se obtiene una {@link OfertaAnalizada}.
 */
public record ResultadoAnalisis(Optional<OfertaAnalizada> oferta, List<String> motivosExclusion) {

    public static ResultadoAnalisis excluida(List<String> motivos) {
        return new ResultadoAnalisis(Optional.empty(), List.copyOf(motivos));
    }

    public static ResultadoAnalisis aceptada(OfertaAnalizada oferta) {
        return new ResultadoAnalisis(Optional.of(oferta), List.of());
    }

    public boolean excluida() {
        return oferta.isEmpty();
    }
}
