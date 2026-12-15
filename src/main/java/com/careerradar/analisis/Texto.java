package com.careerradar.analisis;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Normalización de texto para buscar palabras clave sin depender de
 * mayúsculas, tildes ni signos de puntuación.
 */
final class Texto {

    private Texto() {
    }

    /** Minúsculas, sin tildes y con los espacios colapsados. Conserva la puntuación. */
    static String normalizar(String s) {
        if (s == null) {
            return "";
        }
        String sinTildes = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return sinTildes.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip();
    }

    /**
     * Solo palabras: como {@link #normalizar} pero cambiando la puntuación por espacios
     * (se conservan + y #, para "c++" o "c#") y rodeado de un espacio a cada lado,
     * para poder buscar frases completas con {@code contains(" frase ")}.
     */
    static String palabras(String s) {
        String t = normalizar(s).replaceAll("[^a-z0-9+#]+", " ").strip();
        return " " + t + " ";
    }

    /** ¿Aparece la frase (ya normalizada) como palabras completas? */
    static boolean contiene(String palabras, String frase) {
        return palabras.contains(" " + frase + " ");
    }

    /**
     * Posiciones donde aparece la frase como palabras completas y NO va negada
     * justo antes ("sin atención telefónica", "no es call center", "without phone support").
     * Devuelve true si hay al menos una aparición afirmativa.
     */
    static boolean contieneAfirmativo(String palabras, String frase) {
        String buscada = " " + frase + " ";
        int desde = 0;
        while (true) {
            int i = palabras.indexOf(buscada, desde);
            if (i < 0) {
                return false;
            }
            if (!negadaAntes(palabras, i)) {
                return true;
            }
            desde = i + 1;
        }
    }

    private static final List<String> NEGACIONES = List.of("sin", "no", "ni", "without", "not", "nada de", "cero", "sense", "cap");

    /** Mira las 3 palabras anteriores a la posición buscando una negación. */
    private static boolean negadaAntes(String palabras, int posicion) {
        String antes = palabras.substring(0, posicion).strip();
        String[] trozos = antes.isEmpty() ? new String[0] : antes.split(" ");
        List<String> ultimas = new ArrayList<>();
        for (int k = Math.max(0, trozos.length - 3); k < trozos.length; k++) {
            ultimas.add(trozos[k]);
        }
        String ventana = " " + String.join(" ", ultimas) + " ";
        return NEGACIONES.stream().anyMatch(n -> ventana.contains(" " + n + " "));
    }
}
