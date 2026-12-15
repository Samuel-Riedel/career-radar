package com.careerradar.analisis;

/** Atajos para construir ofertas de prueba. */
final class Ofertas {

    private Ofertas() {
    }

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
