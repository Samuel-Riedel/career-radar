package com.careerradar.analisis;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import com.careerradar.dominio.Idioma;
import com.careerradar.dominio.Perfil;

/**
 * What a user can really do and what they look for (tables perfiles_candidato and habilidades_usuario).
 * It is all the score knows about the person. What they have not said is null (or empty) and scores neutral.
 *
 * @param salarioReferencia gross yearly salary, only a GUIDE: a lower one never discards an offer
 * @param ciudad            city in Spain where they can work on site or hybrid
 * @param anosExperiencia   up to how many years of required experience suit them
 * @param idiomas           languages their CVs cover
 */
public record PerfilCandidato(BigDecimal salarioReferencia, String ciudad, Integer anosExperiencia, Set<Idioma> idiomas,
        List<Habilidad> habilidades) {

    /** Someone who has not filled in their profile yet. */
    public static final PerfilCandidato VACIO = new PerfilCandidato(null, null, null, Set.of(), List.of());

    /**
     * Something the user can do. If it is in the catalogue of {@link Tecnologias} ("postgres") it takes the
     * catalogue name ("PostgreSQL"); any other ("geriatría", "carretillero") is looked for in the offers as written.
     *
     * @param soloCategorias categories where it counts; empty = all of them
     */
    public record Habilidad(String nombre, Set<Perfil> soloCategorias) {

        public Habilidad {
            nombre = Tecnologias.canonico(nombre).orElse(nombre.strip());
            soloCategorias = Set.copyOf(soloCategorias);
        }

        /** How the offers are searched for it: without case, accents or punctuation; "" if it has no letters or digits. */
        public String clave() {
            return Texto.palabras(nombre).strip();
        }

        /** Not in the catalogue: only this user's offers are searched for it. */
        boolean propia() {
            return !Tecnologias.CATALOGO.containsKey(nombre);
        }

        private boolean cuentaEn(Perfil perfil) {
            return soloCategorias.isEmpty() || soloCategorias.contains(perfil);
        }
    }

    public PerfilCandidato {
        ciudad = ciudad == null || ciudad.isBlank() ? null : ciudad.strip();
        idiomas = Set.copyOf(idiomas);
        habilidades = List.copyOf(habilidades);
    }

    boolean domina(Perfil perfil, String tecnologia) {
        return habilidades.stream().anyMatch(h -> h.nombre().equals(tecnologia) && h.cuentaEn(perfil));
    }

    /** The user's own skills (outside the catalogue) that count in this category. */
    List<String> propias(Perfil perfil) {
        return habilidades.stream().filter(h -> h.propia() && h.cuentaEn(perfil)).map(Habilidad::nombre).toList();
    }

    /** Whether the user has this skill in any category. Used by the dashboard ranking. */
    public boolean tiene(String tecnologia) {
        return habilidades.stream().anyMatch(h -> h.nombre().equals(tecnologia));
    }

    boolean cubre(Idioma idioma) {
        // There are no CVs in Catalan: those offers use the Spanish one.
        return idiomas.contains(idioma) || idioma == Idioma.CA && idiomas.contains(Idioma.ES);
    }

    /** The city as a phrase to look for: "Santa Cruz de Tenerife, España" -> "santa cruz de tenerife"; "" if none. */
    public String ciudadNormalizada() {
        return ciudad == null ? "" : Texto.palabras(ciudad.split("[,(]", 2)[0]).strip();
    }
}
