package com.careerradar.analisis;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import com.careerradar.analisis.PerfilCandidato.Habilidad;
import com.careerradar.dominio.Idioma;
import com.careerradar.dominio.Perfil;

/** Atajos para construir ofertas de prueba. */
final class Ofertas {

    private Ofertas() {
    }

    /** Lo mismo que db/schema.sql inserta de inicio en dominios_bloqueados. */
    static final ListaNegraDominios LISTA_INICIAL = ListaNegraDominios.fija(List.of("jobleads.com", "trabajo.org"));

    private static final List<Habilidad> COMUNES = Stream.of("Java", "SQL", "PostgreSQL", "Linux", "Docker", "Git", "Maven", "Python")
            .map(n -> new Habilidad(n, Set.of())).toList();

    /** The initial profile of schema.sql (Samuel's), with an invented reference salary. */
    static final PerfilCandidato PERFIL_INICIAL = new PerfilCandidato(BigDecimal.valueOf(20_000), "Barcelona", 2,
            Set.of(Idioma.ES, Idioma.EN), Stream.concat(COMUNES.stream(), Stream.of(
            new Habilidad("OSINT", Set.of(Perfil.MOD_OPS)),
            new Habilidad("Excel", Set.of(Perfil.MOD_OPS, Perfil.BACK_OFFICE)),
            new Habilidad("Google Sheets", Set.of(Perfil.MOD_OPS, Perfil.BACK_OFFICE)),
            new Habilidad("Jira", Set.of(Perfil.BACK_OFFICE)))).toList());

    /** Lo mismo que db/schema.sql inserta de inicio en categorias_config (CALL_CENTER desactivada). */
    static final CategoriasActivas CATEGORIAS_INICIALES = CategoriasActivas.fijas(java.util.EnumSet.of(
            Perfil.DEV, Perfil.IT, Perfil.MOD_OPS, Perfil.BACK_OFFICE));

    static OfertaEntrada oferta(String titulo, String descripcion) {
        return new OfertaEntrada("https://www.infojobs.net/oferta/1", "InfoJobs", "Acme", titulo, descripcion, null);
    }

    static OfertaEntrada oferta(String titulo, String descripcion, String ubicacion) {
        return new OfertaEntrada("https://www.infojobs.net/oferta/1", "InfoJobs", "Acme", titulo, descripcion, ubicacion);
    }

    static OfertaEntrada conUrl(String url) {
        return new OfertaEntrada(url, "Otro", "Acme", "Desarrollador Java Junior", "Java y SQL", "Barcelona");
    }
}
