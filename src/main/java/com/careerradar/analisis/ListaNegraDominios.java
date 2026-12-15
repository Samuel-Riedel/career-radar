package com.careerradar.analisis;

import java.util.List;
import java.util.Locale;

/**
 * De dónde salen los dominios bloqueados. En la Fase 3 la implementación leerá la
 * tabla {@code dominios_bloqueados} (solo las filas con {@code activo = true}), así que
 * añadir o desactivar un dominio no requerirá tocar Java ni recompilar.
 */
@FunctionalInterface
public interface ListaNegraDominios {

    /** Dominios activos, en minúsculas y sin "www." (ej. "jobleads.com"). */
    List<String> dominiosActivos();

    /** Lista fija, para pruebas y mientras no haya base de datos. */
    static ListaNegraDominios fija(List<String> dominios) {
        List<String> copia = dominios.stream().map(d -> d.strip().toLowerCase(Locale.ROOT)).toList();
        return () -> copia;
    }
}
