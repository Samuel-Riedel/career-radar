package com.careerradar.persistencia;

import java.util.List;

import com.careerradar.dominio.EstadoOferta;
import com.careerradar.dominio.Perfil;

/**
 * Filtros de la cola de revisión.
 *
 * @param estados       estados a mostrar (por defecto DETECTADA y LISTA_PARA_REVISAR)
 * @param perfil        solo esta categoría, o null para todas las activas
 * @param ventasEnFrio  INCLUIR (por defecto), EXCLUIR o SOLO
 * @param scoreMinimo   0-100
 * @param limite        1-200
 */
public record FiltroCola(List<EstadoOferta> estados, Perfil perfil, VentasEnFrio ventasEnFrio, int scoreMinimo, int limite) {

    public enum VentasEnFrio {
        INCLUIR, EXCLUIR, SOLO
    }
}
