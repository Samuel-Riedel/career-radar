package com.careerradar.dominio;

/**
 * Categoría/perfil al que se asigna una oferta. Cada una se puede activar o desactivar
 * (tabla categorias_config); las inactivas no se procesan.
 * CALL_CENTER: atención al cliente / soporte telefónico entrante o mixto (sin ventas en frío).
 * MOD_OPS: OSINT / fraud / trust & safety investigations (content moderation left it on 2026-12-19).
 * BACK_OFFICE: administrative back office, data entry and content moderation (added 2026-12-19).
 * EXPLORAR: alternative jobs Samuel picks himself in his daily sheet; never assigned by keywords.
 */
public enum Perfil {
    DEV, IT, MOD_OPS, CALL_CENTER, BACK_OFFICE, EXPLORAR
}
