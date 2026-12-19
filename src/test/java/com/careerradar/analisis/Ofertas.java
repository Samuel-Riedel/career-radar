package com.careerradar.analisis;

/** Atajos para construir ofertas de prueba. */
final class Ofertas {

    private Ofertas() {
    }

    /** Lo mismo que db/schema.sql inserta de inicio en dominios_bloqueados. */
    static final ListaNegraDominios LISTA_INICIAL = ListaNegraDominios.fija(java.util.List.of("jobleads.com", "trabajo.org"));

    /** Lo mismo que db/schema.sql inserta de inicio en categorias_config (CALL_CENTER desactivada). */
    static final CategoriasActivas CATEGORIAS_INICIALES = CategoriasActivas.fijas(java.util.EnumSet.of(
            com.careerradar.dominio.Perfil.DEV, com.careerradar.dominio.Perfil.IT, com.careerradar.dominio.Perfil.MOD_OPS,
            com.careerradar.dominio.Perfil.BACK_OFFICE));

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
