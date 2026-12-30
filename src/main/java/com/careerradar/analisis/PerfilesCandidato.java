package com.careerradar.analisis;

/** The candidate profile of each user. The real implementation reads it from the database. */
@FunctionalInterface
public interface PerfilesCandidato {

    /** Never null: {@link PerfilCandidato#VACIO} if the user has none. */
    PerfilCandidato de(int usuarioId);
}
