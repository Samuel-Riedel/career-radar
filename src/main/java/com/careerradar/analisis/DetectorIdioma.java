package com.careerradar.analisis;

import java.util.Set;

import com.careerradar.dominio.Idioma;

/**
 * Detecta si un anuncio está en español o en inglés contando palabras
 * muy frecuentes de cada idioma. En caso de empate, ES.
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

    public Idioma detectar(OfertaEntrada oferta) {
        String[] palabras = Texto.palabras(oferta.titulo() + " " + (oferta.descripcion() == null ? "" : oferta.descripcion()))
                .strip().split(" ");
        int es = 0;
        int en = 0;
        for (String p : palabras) {
            if (ES.contains(p)) {
                es++;
            }
            if (EN.contains(p)) {
                en++;
            }
        }
        return en > es ? Idioma.EN : Idioma.ES;
    }
}
