package com.careerradar.analisis;

import java.util.Objects;

/**
 * Oferta tal como llega de un portal, antes de analizarla.
 * Solo texto: todo lo demás se detecta del propio anuncio.
 *
 * @param url          enlace a la oferta (obligatorio)
 * @param portalOrigen ej. LinkedIn, InfoJobs, Tecnoempleo (obligatorio)
 * @param empresa      obligatorio
 * @param titulo       título del puesto (obligatorio)
 * @param descripcion  texto completo del anuncio (puede ser null)
 * @param ubicacion    ubicación que indica el portal, ej. "Barcelona" (puede ser null)
 */
public record OfertaEntrada(
        String url,
        String portalOrigen,
        String empresa,
        String titulo,
        String descripcion,
        String ubicacion) {

    public OfertaEntrada {
        requerido(url, "url");
        requerido(portalOrigen, "portalOrigen");
        requerido(empresa, "empresa");
        requerido(titulo, "titulo");
    }

    private static void requerido(String valor, String campo) {
        if (Objects.requireNonNull(valor, campo + " es obligatorio").isBlank()) {
            throw new IllegalArgumentException(campo + " no puede estar vacío");
        }
    }

    /** Título + descripción + ubicación, para buscar en todo el anuncio. */
    String textoCompleto() {
        return String.join("\n", titulo, descripcion == null ? "" : descripcion, ubicacion == null ? "" : ubicacion);
    }
}
