package com.careerradar.servicio;

import java.util.List;

/**
 * Qué pasó al registrar una oferta.
 * CREADA: se guardó. DUPLICADA: ya existía (no se ha tocado). EXCLUIDA: no pasó los filtros (no se guarda).
 */
public record ResultadoRegistro(Tipo resultado, Long id, String estado, Integer score, Boolean esVentaEnFrio,
        List<String> motivos) {

    public enum Tipo {
        CREADA, DUPLICADA, EXCLUIDA
    }
}
