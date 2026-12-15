package com.careerradar.dominio;

/**
 * Categoría/perfil al que se asigna una oferta. Cada una se puede activar o desactivar
 * (tabla categorias_config); las inactivas no se procesan.
 * CALL_CENTER: atención al cliente / soporte telefónico entrante o mixto (sin ventas en frío).
 */
public enum Perfil {
    DEV, IT, MOD_OPS, CALL_CENTER
}
