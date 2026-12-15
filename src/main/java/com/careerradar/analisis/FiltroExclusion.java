package com.careerradar.analisis;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Filtros de CLAUDE.md, regla 6.
 * <ul>
 *   <li><b>Excluyen</b> (la oferta no se guarda): solo los dominios de la lista negra
 *       (también subdominios, ej. es.trabajo.org).</li>
 *   <li><b>Solo marcan</b> (se guarda con {@code es_venta_en_frio = true} para filtrar
 *       desde el dashboard): ventas en frío, puerta a puerta, televenta.</li>
 * </ul>
 * La atención telefónica no se filtra aquí: es la categoría CALL_CENTER ({@link ClasificadorPerfil}).
 * Las menciones negadas ("sin cold calling") no cuentan.
 */
public class FiltroExclusion {

    public enum Categoria {
        DOMINIO_BLOQUEADO
    }

    public record Motivo(Categoria categoria, String detalle) {
    }

    /**
     * @param motivos        motivos de exclusión; si hay alguno, la oferta se descarta
     * @param ventasEnFrio   frases de venta en frío encontradas (no excluyen, solo marcan)
     */
    public record Resultado(List<Motivo> motivos, List<String> ventasEnFrio) {

        public boolean excluida() {
            return !motivos.isEmpty();
        }

        public boolean esVentaEnFrio() {
            return !ventasEnFrio.isEmpty();
        }

        public String resumen() {
            return motivos.stream().map(m -> m.categoria() + ": " + m.detalle()).reduce((a, b) -> a + "; " + b).orElse("");
        }
    }

    static final List<String> FRASES_VENTAS_FRIO = List.of(
            "cold calling", "cold call", "cold calls", "llamadas en frio", "venta en frio", "ventas en frio",
            "puerta fria", "puerta a puerta", "door to door",
            "telemarketing", "televenta", "televentas", "venta telefonica", "ventas telefonicas",
            "captacion de clientes por telefono", "telesales");

    private final ListaNegraDominios listaNegra;

    public FiltroExclusion(ListaNegraDominios listaNegra) {
        this.listaNegra = listaNegra;
    }

    public Resultado evaluar(OfertaEntrada oferta) {
        List<Motivo> motivos = new ArrayList<>();

        String dominio = dominioBloqueado(oferta.url(), listaNegra.dominiosActivos());
        if (dominio != null) {
            motivos.add(new Motivo(Categoria.DOMINIO_BLOQUEADO, dominio));
        }

        String texto = Texto.palabras(oferta.textoCompleto());
        List<String> ventas = FRASES_VENTAS_FRIO.stream().filter(f -> Texto.contieneAfirmativo(texto, f)).toList();
        return new Resultado(List.copyOf(motivos), ventas);
    }

    /** Devuelve el dominio bloqueado que coincide (también subdominios, ej. es.trabajo.org), o null. */
    static String dominioBloqueado(String url, List<String> bloqueados) {
        String host;
        try {
            host = URI.create(url.strip()).getHost();
        } catch (IllegalArgumentException e) {
            host = null;
        }
        if (host == null) {
            // URL mal formada: buscar el dominio en el texto, mejor excluir de más que de menos.
            String t = url.toLowerCase(Locale.ROOT);
            return bloqueados.stream().filter(t::contains).findFirst().orElse(null);
        }
        String h = host.toLowerCase(Locale.ROOT);
        return bloqueados.stream()
                .filter(d -> h.equals(d) || h.endsWith("." + d))
                .findFirst()
                .orElse(null);
    }
}
