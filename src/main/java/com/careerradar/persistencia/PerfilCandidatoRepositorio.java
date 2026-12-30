package com.careerradar.persistencia;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.careerradar.analisis.PerfilCandidato;
import com.careerradar.analisis.PerfilesCandidato;
import com.careerradar.dominio.Idioma;
import com.careerradar.dominio.Perfil;

/** Reads the candidate profile of each user (perfiles_candidato + habilidades_usuario). */
@Repository
public class PerfilCandidatoRepositorio implements PerfilesCandidato {

    private final JdbcClient jdbc;

    public PerfilCandidatoRepositorio(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public PerfilCandidato de(int usuarioId) {
        List<PerfilCandidato.Habilidad> habilidades = jdbc.sql(
                "SELECT nombre, solo_categorias FROM habilidades_usuario WHERE usuario_id = :usuario ORDER BY lower(nombre)")
                .param("usuario", usuarioId)
                .query((rs, n) -> new PerfilCandidato.Habilidad(rs.getString("nombre"),
                        valores(rs, "solo_categorias", Perfil.class))).list();
        return jdbc.sql("""
                SELECT salario_referencia, ciudad, anos_experiencia, idiomas FROM perfiles_candidato WHERE usuario_id = :usuario
                """).param("usuario", usuarioId)
                .query((rs, n) -> new PerfilCandidato(rs.getBigDecimal("salario_referencia"), rs.getString("ciudad"),
                        rs.getObject("anos_experiencia", Integer.class), valores(rs, "idiomas", Idioma.class), habilidades))
                .optional().orElse(PerfilCandidato.VACIO);
    }

    /** The values of a TEXT[] column; none if it is NULL. */
    private static <E extends Enum<E>> Set<E> valores(ResultSet rs, String columna, Class<E> tipo) throws SQLException {
        Set<E> valores = EnumSet.noneOf(tipo);
        Array array = rs.getArray(columna);
        if (array != null) {
            for (String codigo : (String[]) array.getArray()) {
                valores.add(Enum.valueOf(tipo, codigo));
            }
        }
        return valores;
    }
}
