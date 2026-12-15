package com.careerradar.analisis;

import java.util.List;

/**
 * Desglose transparente de la puntuación (se guarda como JSON en ofertas.desglose_score).
 *
 * @param componentes los 5 bloques de la fórmula, en orden
 * @param total       suma de los puntos (0-100)
 * @param umbral      puntuación mínima para LISTA_PARA_REVISAR
 */
public record DesgloseScore(List<Componente> componentes, int total, int umbral) {

    /**
     * @param clave   identificador estable (rol, tecnologias, nivel, condiciones, ubicacion)
     * @param puntos  puntos obtenidos
     * @param maximo  puntos posibles
     * @param motivos explicación legible de cada suma o resta
     */
    public record Componente(String clave, int puntos, int maximo, List<String> motivos) {
    }
}
