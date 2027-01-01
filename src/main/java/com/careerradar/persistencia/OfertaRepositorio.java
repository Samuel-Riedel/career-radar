package com.careerradar.persistencia;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.careerradar.analisis.OfertaAnalizada;
import com.careerradar.dominio.EstadoOferta;

/**
 * Acceso a la tabla ofertas. No hay ningún DELETE: la base de datos lo impide igualmente.
 * El único UPDATE es el cambio de estado (con su fila en historial_estados).
 * Every method takes the user first: an offer of somebody else is the same as one that does not exist.
 */
@Repository
public class OfertaRepositorio {

    private final JdbcClient jdbc;

    public OfertaRepositorio(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Datos que no salen del análisis sino de quien registra la oferta. */
    public record DatosEnvio(String canalEnvio, String urlAplicacion, Integer cuentaPortalId, LocalDate fechaPublicacion,
            boolean fromSheet) {

        /** An offer that did not come from Samuel's sheet. */
        public DatosEnvio(String canalEnvio, String urlAplicacion, Integer cuentaPortalId, LocalDate fechaPublicacion) {
            this(canalEnvio, urlAplicacion, cuentaPortalId, fechaPublicacion, false);
        }
    }

    /** id de una oferta ya guardada con la misma URL normalizada o el mismo hash. */
    public Optional<Long> buscarDuplicado(int usuarioId, String urlNormalizada, String hash) {
        return jdbc.sql("""
                SELECT id FROM ofertas WHERE usuario_id = :usuario AND (url_oferta = :url OR hash_dedup = :hash)
                ORDER BY id LIMIT 1
                """)
                .param("usuario", usuarioId)
                .param("url", urlNormalizada)
                .param("hash", hash)
                .query(Long.class)
                .optional();
    }

    /**
     * INSERT idempotente: si otra petición la guardó a la vez (misma URL o hash),
     * no inserta nada y devuelve vacío. Nunca modifica la fila existente.
     */
    public Optional<Long> insertar(int usuarioId, OfertaAnalizada a, DatosEnvio envio) {
        BigDecimal horas = a.horasSemanales();
        return jdbc.sql("""
                INSERT INTO ofertas (
                    usuario_id, url_oferta, portal_origen, canal_envio, url_aplicacion, cuenta_portal_id,
                    empresa, titulo_puesto, perfil_asignado, idioma, cv_archivo, modalidad, ubicacion,
                    nivel, horas_semanales, tipo_jornada, tipo_contrato,
                    salario_min, salario_max, salario_explicito, salario_periodo_origen,
                    tecnologias, score_compatibilidad, desglose_score, probabilidad_llamada,
                    estado, fecha_publicacion, es_venta_en_frio, importada_de_hoja)
                VALUES (
                    :usuario, :url, :portal, :canal, :urlAplicacion, :cuenta,
                    :empresa, :titulo, :perfil, :idioma, :cv, :modalidad, :ubicacion,
                    :nivel, :horas, :jornada, :contrato,
                    :salarioMin, :salarioMax, :salarioExplicito, :periodo,
                    :tecnologias, :score, CAST(:desglose AS jsonb), :probabilidad,
                    :estado, :fechaPublicacion, :ventaEnFrio, :fromSheet)
                ON CONFLICT DO NOTHING
                RETURNING id
                """)
                .param("usuario", usuarioId)
                .param("url", a.urlNormalizada())
                .param("portal", a.entrada().portalOrigen().strip())
                .param("canal", envio.canalEnvio())
                .param("urlAplicacion", envio.urlAplicacion())
                .param("cuenta", envio.cuentaPortalId())
                .param("empresa", a.entrada().empresa().strip())
                .param("titulo", a.entrada().titulo().strip())
                .param("perfil", a.perfil().name())
                .param("idioma", a.idioma().name())
                .param("cv", a.cv().archivo())
                .param("modalidad", a.modalidad().name())
                .param("ubicacion", a.entrada().ubicacion())
                .param("nivel", a.nivel().name())
                .param("horas", horas)
                .param("jornada", a.tipoJornada().name())
                .param("contrato", a.tipoContrato().name())
                .param("salarioMin", a.salarioMin())
                .param("salarioMax", a.salarioMax())
                .param("salarioExplicito", a.salarioExplicito())
                .param("periodo", a.periodoSalario() == null ? null : a.periodoSalario().name())
                .param("tecnologias", a.tecnologias().toArray(String[]::new))
                .param("score", a.score())
                .param("desglose", a.desgloseJson())
                .param("probabilidad", a.probabilidadLlamada().name())
                .param("estado", a.estado().name())
                .param("fechaPublicacion", envio.fechaPublicacion())
                .param("ventaEnFrio", a.esVentaEnFrio())
                .param("fromSheet", envio.fromSheet())
                .query(Long.class)
                .optional();
    }

    private static final String COLUMNAS_RESUMEN = """
            o.id, o.empresa, o.titulo_puesto, o.portal_origen, o.url_oferta, o.perfil_asignado, o.idioma,
            o.cv_archivo, o.modalidad, o.ubicacion, o.nivel, o.horas_semanales, o.tipo_jornada, o.tipo_contrato,
            o.salario_min, o.salario_max, o.salario_explicito, o.salario_periodo_origen, o.tecnologias,
            o.score_compatibilidad, o.probabilidad_llamada, o.canal_envio, o.url_aplicacion, o.borrador_presentacion,
            o.es_venta_en_frio, o.estado,
            o.fecha_deteccion, o.importada_de_hoja
            """;

    private static OfertaResumen resumen(ResultSet rs) throws SQLException {
        return new OfertaResumen(
                rs.getLong("id"), rs.getString("empresa"), rs.getString("titulo_puesto"), rs.getString("portal_origen"),
                rs.getString("url_oferta"), rs.getString("perfil_asignado"), rs.getString("idioma"),
                rs.getString("cv_archivo"), rs.getString("modalidad"), rs.getString("ubicacion"), rs.getString("nivel"),
                Filas.decimal(rs, "horas_semanales"), rs.getString("tipo_jornada"), rs.getString("tipo_contrato"),
                Filas.decimal(rs, "salario_min"), Filas.decimal(rs, "salario_max"), rs.getBoolean("salario_explicito"),
                rs.getString("salario_periodo_origen"), Filas.textos(rs, "tecnologias"),
                rs.getInt("score_compatibilidad"), rs.getString("probabilidad_llamada"), rs.getString("canal_envio"),
                rs.getString("url_aplicacion"), rs.getString("borrador_presentacion"),
                rs.getBoolean("es_venta_en_frio"), rs.getString("estado"), Filas.fechaHora(rs, "fecha_deteccion"),
                rs.getBoolean("importada_de_hoja"), List.of());
    }

    /**
     * Offers the user applied to, whatever happened next. One moved back to pending was marked by mistake: not counted.
     * CADUCADA and DESCARTADA only count if the history says they were APLICADA before.
     */
    public List<PreviousApplication> applications(int userId) {
        return jdbc.sql("""
                SELECT o.id, o.empresa, o.titulo_puesto, o.portal_origen, o.url_oferta, o.estado, o.fecha_aplicacion
                FROM ofertas o
                WHERE o.usuario_id = :user
                  AND (o.estado IN ('APLICADA', 'PRUEBA_TECNICA', 'ENTREVISTA', 'OFERTA', 'CONTRATADO', 'RECHAZADA')
                       OR o.estado IN ('CADUCADA', 'DESCARTADA') AND EXISTS (
                           SELECT 1 FROM historial_estados h WHERE h.oferta_id = o.id AND h.estado_nuevo = 'APLICADA'))
                ORDER BY o.fecha_aplicacion DESC NULLS LAST, o.id DESC
                """).param("user", userId)
                .query((rs, n) -> new PreviousApplication(rs.getLong("id"), rs.getString("empresa"), rs.getString("titulo_puesto"),
                        rs.getString("portal_origen"), rs.getString("url_oferta"), rs.getString("estado"),
                        Filas.fechaHora(rs, "fecha_aplicacion"), null))
                .list();
    }

    /** Letters with accents and their plain form, for the queue's text search (same length, letter by letter). */
    private static final String ACCENTED = "áéíóúàèìòùäëïöüâêîôûñçÁÉÍÓÚÀÈÌÒÙÄËÏÖÜÂÊÎÔÛÑÇ";
    private static final String PLAIN = "aeiouaeiouaeiouaeiouncAEIOUAEIOUAEIOUAEIOUNC";

    /** SQL: the title of offer "o" as JobGroup patterns expect it (lower case, no accents, only words, a space on each side). */
    public static final String TITLE_WORDS = "(' ' || regexp_replace(lower(translate(o.titulo_puesto, '" + ACCENTED + "', '" + PLAIN
            + "')), '[^a-z0-9+#]+', ' ', 'g') || ' ')";

    /** Cola de revisión: solo categorías activas, en el orden pedido (por defecto, de mayor a menor puntuación). */
    public List<OfertaResumen> cola(int usuarioId, FiltroCola f) {
        StringBuilder sql = new StringBuilder("SELECT " + COLUMNAS_RESUMEN + """
                FROM ofertas o
                JOIN categorias_usuario c ON c.usuario_id = o.usuario_id AND c.codigo = o.perfil_asignado AND c.activa
                WHERE o.usuario_id = :usuario AND o.estado IN (:estados) AND o.score_compatibilidad >= :minimo
                """);
        Map<String, Object> p = new HashMap<>();
        p.put("usuario", usuarioId);
        p.put("estados", f.estados().stream().map(EstadoOferta::name).toList());
        p.put("minimo", f.scoreMinimo());
        if (f.perfil() != null) {
            sql.append(" AND o.perfil_asignado = :perfil");
            p.put("perfil", f.perfil().name());
        }
        if (f.levels() != null && !f.levels().isEmpty()) {
            sql.append(" AND o.nivel IN (:levels)");
            p.put("levels", f.levels().stream().map(Enum::name).toList());
        }
        if (f.modalities() != null && !f.modalities().isEmpty()) {
            sql.append(" AND o.modalidad IN (:modalities)");
            p.put("modalities", f.modalities().stream().map(Enum::name).toList());
        }
        if (f.text() != null && !f.text().isBlank()) {
            // Every word must appear in the title, company or portal; LIKE wildcards in the input are taken literally.
            p.put("accented", ACCENTED);
            p.put("plain", PLAIN);
            String[] words = f.text().strip().toLowerCase().split("\\s+");
            for (int i = 0; i < words.length && i < 8; i++) {
                // Accents are removed before lower(), which then only has to handle ASCII (works in any DB locale).
                sql.append(" AND lower(translate(o.titulo_puesto || ' ' || o.empresa || ' ' || o.portal_origen, :accented, :plain))"
                        + " LIKE :word").append(i).append(" ESCAPE '\\'");
                String plain = java.text.Normalizer.normalize(words[i], java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
                p.put("word" + i, "%" + plain.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
            }
        }
        if (f.jobGroups() != null && !f.jobGroups().isEmpty()) {
            p.put("jobGroups", f.jobGroups().stream().map(g -> g.titlePattern).collect(java.util.stream.Collectors.joining("|")));
            sql.append(" AND " + TITLE_WORDS + " ~ :jobGroups");
        }
        switch (f.sheet() == null ? FiltroCola.Sheet.INCLUDE : f.sheet()) {
            case EXCLUDE -> sql.append(" AND NOT o.importada_de_hoja");
            case ONLY -> sql.append(" AND o.importada_de_hoja");
            case INCLUDE -> { }
        }
        switch (f.ventasEnFrio()) {
            case EXCLUIR -> sql.append(" AND NOT o.es_venta_en_frio");
            case SOLO -> sql.append(" AND o.es_venta_en_frio");
            case INCLUIR -> { }
        }
        sql.append(" ORDER BY ").append((f.sort() == null ? FiltroCola.Sort.SCORE_DESC : f.sort()).orderBy).append(" LIMIT :limite");
        p.put("limite", f.limite());
        return jdbc.sql(sql.toString()).params(p).query((rs, n) -> resumen(rs)).list();
    }

    public Optional<OfertaDetalle> detalle(int usuarioId, long id, List<HistorialEstado> historial) {
        RowMapper<OfertaDetalle> mapper = (rs, n) -> new OfertaDetalle(
                resumen(rs), Filas.entero(rs, "cuenta_portal_id"), rs.getString("moneda"),
                rs.getString("desglose_score"), rs.getString("motivo_descarte"),
                Filas.fecha(rs, "fecha_publicacion"), Filas.fechaHora(rs, "fecha_aplicacion"), rs.getString("notas_usuario"),
                historial);
        return jdbc.sql("SELECT " + COLUMNAS_RESUMEN + """
                , o.cuenta_portal_id, o.moneda, o.desglose_score::text AS desglose_score,
                  o.motivo_descarte, o.fecha_publicacion, o.fecha_aplicacion, o.notas_usuario
                FROM ofertas o WHERE o.id = :id AND o.usuario_id = :usuario
                """).param("id", id).param("usuario", usuarioId).query(mapper).optional();
    }

    /** Estado y puntuación actuales, bloqueando la fila hasta el final de la transacción. */
    public record EstadoActual(EstadoOferta estado, int score) {
    }

    public Optional<EstadoActual> bloquearParaCambio(int usuarioId, long id) {
        return jdbc.sql("SELECT estado, score_compatibilidad FROM ofertas WHERE id = :id AND usuario_id = :usuario FOR UPDATE")
                .param("usuario", usuarioId)
                .param("id", id)
                .query((rs, n) -> new EstadoActual(EstadoOferta.valueOf(rs.getString(1)), rs.getInt(2)))
                .optional();
    }

    /**
     * Cambia el estado. Al pasar a APLICADA guarda la fecha (solo la primera vez);
     * al pasar a DESCARTADA o RECHAZADA guarda el motivo si se da.
     */
    public void cambiarEstado(int usuarioId, long id, EstadoOferta nuevo, String motivoDescarte) {
        jdbc.sql("""
                UPDATE ofertas SET
                    estado = :estado,
                    fecha_aplicacion = CASE WHEN :estado = 'APLICADA' THEN COALESCE(fecha_aplicacion, NOW())
                                            ELSE fecha_aplicacion END,
                    motivo_descarte = CASE WHEN :estado IN ('DESCARTADA', 'RECHAZADA') THEN COALESCE(:motivo, motivo_descarte)
                                           ELSE motivo_descarte END
                WHERE id = :id AND usuario_id = :usuario
                """)
                .param("usuario", usuarioId)
                .param("estado", nuevo.name())
                .param("motivo", motivoDescarte)
                .param("id", id)
                .update();
    }
}
