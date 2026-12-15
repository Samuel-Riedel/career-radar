package com.careerradar.analisis;

import java.util.Set;

import com.careerradar.dominio.Idioma;

/**
 * Detecta si un anuncio está en español, inglés o catalán contando palabras muy frecuentes
 * de cada idioma. En caso de empate, ES. Las palabras catalanas son solo las que no existen
 * en español ("amb", "els", "feina"...), para no confundir un anuncio en español con uno en catalán.
 */
public class DetectorIdioma {

    private static final Set<String> ES = Set.of(
            "de", "la", "el", "que", "y", "en", "los", "las", "para", "con", "una", "un", "por", "del", "se",
            "al", "como", "tu", "nuestro", "nuestra", "buscamos", "ofrecemos", "requisitos", "experiencia",
            "empresa", "trabajo", "funciones", "conocimientos", "valorable", "puesto", "equipo", "es", "sera");

    private static final Set<String> EN = Set.of(
            "the", "and", "of", "to", "for", "with", "you", "we", "our", "are", "is", "will", "your", "an",
            "be", "on", "as", "offer", "looking", "requirements", "experience", "skills", "team", "role",
            "company", "work", "knowledge", "job", "responsibilities", "plus", "join");

    /** Very common Catalan words that are not Spanish or English words ("amb", "els", "feina"...). */
    private static final Set<String> CA_ONLY = Set.of(
            "i", "els", "amb", "dels", "pel", "pels", "nostre", "nostra", "nostres", "oferim", "busquem", "cerquem",
            "requisits", "feina", "funcions", "coneixements", "lloc", "treball", "sou", "hores", "setmanals",
            "aquest", "aquesta", "tambe", "incorporacio", "seva", "seu", "formacio", "gestio", "atencio", "tasques",
            "teves", "teu", "valorarem", "anys", "nivell", "catala", "parlat", "escrit", "empreses", "persones");

    /** Words of the Spanish list that are also Catalan; they say nothing about Spanish vs Catalan. */
    private static final Set<String> SHARED_WITH_CA = Set.of(
            "de", "la", "el", "que", "en", "un", "una", "del", "al", "es", "tu", "experiencia", "empresa",
            "valorable", "sera");

    public Idioma detectar(OfertaEntrada oferta) {
        String[] palabras = Texto.palabras(oferta.titulo() + " " + (oferta.descripcion() == null ? "" : oferta.descripcion()))
                .strip().split(" ");
        int es = 0;
        int esOnly = 0;
        int en = 0;
        int ca = 0;
        for (String p : palabras) {
            if (ES.contains(p)) {
                es++;
                if (!SHARED_WITH_CA.contains(p)) {
                    esOnly++;
                }
            }
            if (EN.contains(p)) {
                en++;
            }
            if (CA_ONLY.contains(p)) {
                ca++;
            }
        }
        if (en > es && en > ca) {
            return Idioma.EN;
        }
        // Catalan when its own words outnumber the words that are only Spanish.
        return ca > esOnly ? Idioma.CA : Idioma.ES;
    }
}
