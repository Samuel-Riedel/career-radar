package com.careerradar.persistencia;

import java.util.List;

import com.careerradar.dominio.EstadoOferta;
import com.careerradar.dominio.JobGroup;
import com.careerradar.dominio.Modalidad;
import com.careerradar.dominio.Nivel;
import com.careerradar.dominio.Perfil;

/**
 * Filtros de la cola de revisión.
 *
 * @param estados       estados a mostrar (por defecto DETECTADA y LISTA_PARA_REVISAR)
 * @param perfil        solo esta categoría, o null para todas las activas
 * @param ventasEnFrio  INCLUIR (por defecto), EXCLUIR o SOLO
 * @param scoreMinimo   0-100
 * @param limite        1-200
 * @param levels        only offers with one of these levels; null or empty = every level
 * @param modalities    only offers with one of these work modes; null or empty = every mode
 * @param text          words that must all appear in the title, company or portal (case and accents ignored); null = no text filter
 * @param sort          order of the list; null = highest score first
 * @param sheet         offers from Samuel's daily sheet: INCLUDE (default), EXCLUDE or ONLY; null = INCLUDE
 * @param jobGroups     only offers whose title fits one of these kinds of job, whatever their category; null or empty = all
 */
public record FiltroCola(List<EstadoOferta> estados, Perfil perfil, VentasEnFrio ventasEnFrio, int scoreMinimo, int limite,
        List<Nivel> levels, List<Modalidad> modalities, String text, Sort sort, Sheet sheet, List<JobGroup> jobGroups) {

    /** Without the sheet filter: offers from the sheet are shown. */
    public FiltroCola(List<EstadoOferta> estados, Perfil perfil, VentasEnFrio ventasEnFrio, int scoreMinimo, int limite,
            List<Nivel> levels, List<Modalidad> modalities, String text, Sort sort) {
        this(estados, perfil, ventasEnFrio, scoreMinimo, limite, levels, modalities, text, sort, Sheet.INCLUDE, null);
    }

    /** Shorter form used by older callers: no work-mode or text filter, best score first. */
    public FiltroCola(List<EstadoOferta> estados, Perfil perfil, VentasEnFrio ventasEnFrio, int scoreMinimo, int limite,
            List<Nivel> levels) {
        this(estados, perfil, ventasEnFrio, scoreMinimo, limite, levels, null, null, null);
    }

    /** How the queue is ordered. Ties always fall back to the newest offer, so the order is stable. */
    public enum Sort {
        /** Highest compatibility first (default). */
        SCORE_DESC("o.score_compatibilidad DESC, o.fecha_deteccion DESC, o.id DESC"),
        /** Lowest compatibility first. */
        SCORE_ASC("o.score_compatibilidad ASC, o.fecha_deteccion DESC, o.id DESC"),
        /** Most recently added to Career Radar first. */
        ADDED_NEWEST("o.fecha_deteccion DESC, o.id DESC"),
        /** Oldest in Career Radar first. */
        ADDED_OLDEST("o.fecha_deteccion ASC, o.id ASC"),
        /** Most recently published by the company first; offers without a publication date go last. */
        PUBLISHED_NEWEST("o.fecha_publicacion DESC NULLS LAST, o.fecha_deteccion DESC, o.id DESC");

        final String orderBy;

        Sort(String orderBy) {
            this.orderBy = orderBy;
        }
    }

    /** Whether to show the offers imported from Samuel's daily sheet. */
    public enum Sheet {
        INCLUDE, EXCLUDE, ONLY
    }

    public enum VentasEnFrio {
        INCLUIR, EXCLUIR, SOLO
    }
}
