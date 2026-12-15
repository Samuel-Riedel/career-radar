package com.careerradar.cv;

/**
 * Los 6 CVs estáticos y verificados. Son los ÚNICOS archivos que el sistema
 * puede asignar a una oferta; nunca se generan ni modifican.
 */
public enum CvEstatico {
    DEV_ES("DEV", "ES", "CV_Dev_ES.pdf"),
    DEV_EN("DEV", "EN", "CV_Dev_EN.pdf"),
    IT_ES("IT", "ES", "CV_IT_ES.pdf"),
    IT_EN("IT", "EN", "CV_IT_EN.pdf"),
    MOD_OPS_ES("MOD_OPS", "ES", "CV_ModOps_ES.pdf"),
    MOD_OPS_EN("MOD_OPS", "EN", "CV_ModOps_EN.pdf");

    private final String perfil;
    private final String idioma;
    private final String archivo;

    CvEstatico(String perfil, String idioma, String archivo) {
        this.perfil = perfil;
        this.idioma = idioma;
        this.archivo = archivo;
    }

    public String perfil() {
        return perfil;
    }

    public String idioma() {
        return idioma;
    }

    public String archivo() {
        return archivo;
    }
}
