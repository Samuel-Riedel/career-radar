package com.careerradar.dominio;

/**
 * Modalidad de trabajo (columna ofertas.modalidad).
 * BARCELONA_*: for users whose city is Barcelona. CIUDAD_*: the same, in any other city (Phase 7.2).
 * OTRA: on site or hybrid somewhere that is not the user's city, or the offer does not say.
 * REMOTO_INTERNACIONAL: remoto sin mencionar España (LATAM, EE. UU., Alemania o sin país); no se descarta.
 */
public enum Modalidad {
    BARCELONA_PRESENCIAL, BARCELONA_HIBRIDO, CIUDAD_PRESENCIAL, CIUDAD_HIBRIDO, REMOTO_ESPANA, REMOTO_INTERNACIONAL, OTRA
}
