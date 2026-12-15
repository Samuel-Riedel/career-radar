package com.careerradar.dedup;

import java.util.HashSet;
import java.util.Set;

/**
 * Recuerda las ofertas ya vistas (por URL normalizada y por hash) para saltarse
 * duplicados dentro de una misma tanda de búsqueda, antes de llegar a la base de datos.
 * La base de datos sigue siendo la garantía final (UNIQUE en url_oferta y hash_dedup).
 */
public class Deduplicador {

    private final Set<String> urls = new HashSet<>();
    private final Set<String> hashes = new HashSet<>();

    /** Marca como ya existente lo que haya en la base de datos (se usará en la Fase 3). */
    public void registrarExistente(String urlNormalizada, String hash) {
        urls.add(urlNormalizada);
        hashes.add(hash);
    }

    /** true la primera vez que se ve una oferta; false si su URL o su hash ya se vieron. */
    public boolean esNueva(String url, String empresa, String titulo, String portal) {
        String u = ClaveDeduplicacion.normalizarUrl(url);
        String h = ClaveDeduplicacion.hash(empresa, titulo, portal);
        if (urls.contains(u) || hashes.contains(h)) {
            return false;
        }
        urls.add(u);
        hashes.add(h);
        return true;
    }
}
