package com.careerradar.cv;

import com.careerradar.dominio.Idioma;
import com.careerradar.dominio.Perfil;

/**
 * Los CVs estáticos y verificados. Son los ÚNICOS archivos que el sistema
 * puede asignar a una oferta; nunca se generan ni modifican.
 * Los 6 originales más los 2 de CALL_CENTER, los 2 de BACK_OFFICE y los 2 de EXPLORAR
 * (los que faltan en ./cvs/ los creará Samuel).
 */
public enum CvEstatico {
    DEV_ES(Perfil.DEV, Idioma.ES, "CV_Dev_ES.pdf"),
    DEV_EN(Perfil.DEV, Idioma.EN, "CV_Dev_EN.pdf"),
    IT_ES(Perfil.IT, Idioma.ES, "CV_IT_ES.pdf"),
    IT_EN(Perfil.IT, Idioma.EN, "CV_IT_EN.pdf"),
    MOD_OPS_ES(Perfil.MOD_OPS, Idioma.ES, "CV_ModOps_ES.pdf"),
    MOD_OPS_EN(Perfil.MOD_OPS, Idioma.EN, "CV_ModOps_EN.pdf"),
    CALL_CENTER_ES(Perfil.CALL_CENTER, Idioma.ES, "CV_CallCenter_ES.pdf"),
    CALL_CENTER_EN(Perfil.CALL_CENTER, Idioma.EN, "CV_CallCenter_EN.pdf"),
    // BACK_OFFICE: the Spanish one exists (2026-12-19); the English one is still to come.
    BACK_OFFICE_ES(Perfil.BACK_OFFICE, Idioma.ES, "CV_BackOffice_ES.pdf"),
    BACK_OFFICE_EN(Perfil.BACK_OFFICE, Idioma.EN, "CV_BackOffice_EN.pdf"),
    // EXPLORAR (alternative jobs from the daily sheet): Samuel will create these two.
    EXPLORAR_ES(Perfil.EXPLORAR, Idioma.ES, "CV_Explorar_ES.pdf"),
    EXPLORAR_EN(Perfil.EXPLORAR, Idioma.EN, "CV_Explorar_EN.pdf");

    private final Perfil perfil;
    private final Idioma idioma;
    private final String archivo;

    CvEstatico(Perfil perfil, Idioma idioma, String archivo) {
        this.perfil = perfil;
        this.idioma = idioma;
        this.archivo = archivo;
    }

    /**
     * El único CV que corresponde a un perfil + idioma (hay exactamente uno por combinación).
     * Las ofertas en catalán usan el CV en español: no hay CVs en catalán.
     */
    public static CvEstatico para(Perfil perfil, Idioma idioma) {
        Idioma cvLanguage = idioma == Idioma.CA ? Idioma.ES : idioma;
        for (CvEstatico cv : values()) {
            if (cv.perfil == perfil && cv.idioma == cvLanguage) {
                return cv;
            }
        }
        throw new IllegalStateException("No hay CV para " + perfil + "/" + idioma);
    }

    public Perfil perfil() {
        return perfil;
    }

    public Idioma idioma() {
        return idioma;
    }

    public String archivo() {
        return archivo;
    }
}
