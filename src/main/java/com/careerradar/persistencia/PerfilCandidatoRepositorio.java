package com.careerradar.persistencia;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.careerradar.analisis.PerfilCandidato;
import com.careerradar.analisis.PerfilesCandidato;
import com.careerradar.dominio.Idioma;
import com.careerradar.dominio.Perfil;

/** Reads and saves the candidate profile of each user (perfiles_candidato + habilidades_usuario). */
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

    /** Replaces the whole profile of the user, skills included. Call it inside a transaction. */
    public void guardar(int usuarioId, PerfilCandidato perfil) {
        // This row is written first: two saves at once wait for each other here.
        jdbc.sql("""
                INSERT INTO perfiles_candidato (usuario_id, salario_referencia, ciudad, anos_experiencia, idiomas)
                VALUES (:usuario, :salario, :ciudad, :anos, :idiomas::text[])
                ON CONFLICT (usuario_id) DO UPDATE SET salario_referencia = EXCLUDED.salario_referencia, ciudad = EXCLUDED.ciudad,
                    anos_experiencia = EXCLUDED.anos_experiencia, idiomas = EXCLUDED.idiomas, actualizado_en = NOW()
                """).param("usuario", usuarioId).param("salario", perfil.salarioReferencia(), Types.NUMERIC)
                .param("ciudad", perfil.ciudad(), Types.VARCHAR).param("anos", perfil.anosExperiencia(), Types.SMALLINT)
                .param("idiomas", array(perfil.idiomas()), Types.VARCHAR).update();
        jdbc.sql("DELETE FROM habilidades_usuario WHERE usuario_id = :usuario").param("usuario", usuarioId).update();
        for (PerfilCandidato.Habilidad h : perfil.habilidades()) {
            jdbc.sql("INSERT INTO habilidades_usuario (usuario_id, nombre, solo_categorias) VALUES (:usuario, :nombre, :categorias::text[])")
                    .param("usuario", usuarioId).param("nombre", h.nombre())
                    .param("categorias", array(h.soloCategorias()), Types.VARCHAR).update();
        }
    }

    /** A TEXT[] literal in the order of the enum; NULL if there are none. */
    private static <E extends Enum<E>> String array(Set<E> valores) {
        return valores.isEmpty() ? null : valores.stream().sorted().map(Enum::name).collect(Collectors.joining(",", "{", "}"));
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
