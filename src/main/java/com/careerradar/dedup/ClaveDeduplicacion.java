package com.careerradar.dedup;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Claves para no guardar dos veces la misma oferta (CLAUDE.md, regla 3):
 * la URL normalizada y el hash de empresa + título + portal.
 */
public final class ClaveDeduplicacion {

    private ClaveDeduplicacion() {
    }

    /** Parámetros de seguimiento que no cambian la oferta. */
    private static final List<String> PARAMETROS_SEGUIMIENTO = List.of(
            "gclid", "fbclid", "msclkid", "trk", "trkinfo", "refid", "trackingid", "ref", "source", "src", "from");

    /**
     * Misma fórmula que la columna generada {@code hash_dedup} de db/schema.sql:
     * md5(lower(btrim(colapsar_espacios(x)))) de empresa|titulo|portal.
     */
    public static String hash(String empresa, String titulo, String portal) {
        String clave = normalizar(empresa) + "|" + normalizar(titulo) + "|" + normalizar(portal);
        try {
            byte[] md5 = MessageDigest.getInstance("MD5").digest(clave.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(md5);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 no disponible", e);
        }
    }

    static String normalizar(String s) {
        return s.replaceAll("\\s+", " ").strip().toLowerCase(Locale.ROOT);
    }

    /**
     * Quita lo que no identifica la oferta: mayúsculas del dominio, puerto por defecto,
     * fragmento (#...), parámetros de seguimiento (utm_*, trk, gclid...) y la barra final.
     * Si la URL no se puede interpretar, se devuelve recortada tal cual.
     */
    public static String normalizarUrl(String url) {
        String limpia = url.strip();
        URI uri;
        try {
            uri = new URI(limpia);
        } catch (URISyntaxException e) {
            return limpia;
        }
        if (uri.getScheme() == null || uri.getHost() == null) {
            return limpia;
        }
        String esquema = uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        int puerto = uri.getPort();
        boolean puertoPorDefecto = puerto == -1 || (esquema.equals("https") && puerto == 443)
                || (esquema.equals("http") && puerto == 80);

        String ruta = uri.getRawPath() == null ? "" : uri.getRawPath();
        while (ruta.length() > 1 && ruta.endsWith("/")) {
            ruta = ruta.substring(0, ruta.length() - 1);
        }
        if (ruta.equals("/")) {
            ruta = "";
        }

        String query = uri.getRawQuery() == null ? "" : Arrays.stream(uri.getRawQuery().split("&"))
                .filter(p -> !p.isBlank())
                .filter(p -> {
                    String nombre = p.split("=", 2)[0].toLowerCase(Locale.ROOT);
                    return !nombre.startsWith("utm_") && !PARAMETROS_SEGUIMIENTO.contains(nombre);
                })
                .collect(Collectors.joining("&"));

        return esquema + "://" + host + (puertoPorDefecto ? "" : ":" + puerto) + ruta
                + (query.isEmpty() ? "" : "?" + query);
    }
}
