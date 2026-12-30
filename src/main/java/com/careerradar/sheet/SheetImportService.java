package com.careerradar.sheet;

import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.careerradar.analisis.AnalizadorOfertas;
import com.careerradar.analisis.AnalizadorOfertas.CategoryHint;
import com.careerradar.analisis.OfertaAnalizada;
import com.careerradar.analisis.OfertaEntrada;
import com.careerradar.analisis.ResultadoAnalisis;
import com.careerradar.dedup.ClaveDeduplicacion;
import com.careerradar.dominio.CanalEnvio;
import com.careerradar.dominio.EstadoOferta;
import com.careerradar.dominio.Perfil;
import com.careerradar.persistencia.OfertaRepositorio;
import com.careerradar.servicio.OfertaServicio;
import com.careerradar.servicio.PeticionInvalida;
import com.careerradar.servicio.ResultadoRegistro;
import com.careerradar.sheet.SheetParser.SheetRow;

/**
 * Imports Samuel's daily job sheet (CSV). Every row goes through the same analysis as the automatic
 * search: blocked domains, category, language, conditions, score and de-duplication.
 * <p>
 * {@link #preview} saves nothing. {@link #importSheet} saves the new offers, copies the state Samuel
 * already wrote in the sheet (Aplicado, Descartado...) and keeps an exact copy of the file, all in one
 * transaction: if anything fails, nothing is saved. Existing offers are never changed, except that a
 * state from the sheet moves an offer still waiting for review (DETECTADA / LISTA_PARA_REVISAR) to that
 * state, through the normal state change that writes the history.
 */
@Service
public class SheetImportService {

    /** What happened (or would happen) to one row. */
    public enum Outcome {
        NEW, DUPLICATE, REPEATED_IN_FILE, EXCLUDED, INVALID
    }

    public record RowResult(int row, String title, String company, String url, String platform, Outcome outcome,
            String reason, String category, String language, Integer score, String level, Boolean coldSales,
            String sheetState, String targetState, boolean stateApplies, Long offerId) {
    }

    public record Report(String fileName, int rows, int newOffers, int duplicates, int repeatedInFile, int excluded,
            int invalid, int statesApplied, Long importId, List<RowResult> results) {
    }

    /** Sheet categories that always go to EXPLORAR, whatever the keywords say (Samuel's decision, 2026-12-16). */
    private static final Set<String> EXPLORE_CATEGORIES = Set.of("alternativos", "out of the box");

    /** Domains of the applicant tracking systems companies use for their own careers pages. */
    private static final List<String> ATS_DOMAINS = List.of("ashbyhq.com", "greenhouse.io", "lever.co", "workable.com",
            "teamtailor.com", "smartrecruiters.com", "personio.de", "personio.com", "recruitee.com", "bamboohr.com",
            "myworkdayjobs.com");

    /** "Publicada 11/12/2026" or "Nueva 11/12/2026" in the comments: the publication date. */
    private static final Pattern PUBLISHED = Pattern.compile(
            "\\b(?:publicada|publicado|nueva|nuevo)\\s+(\\d{1,2})/(\\d{1,2})/(\\d{4})", Pattern.CASE_INSENSITIVE);

    private final AnalizadorOfertas analyzer;
    private final OfertaServicio offers;
    private final OfertaRepositorio offerRepository;
    private final SheetImportRepository imports;

    public SheetImportService(AnalizadorOfertas analyzer, OfertaServicio offers, OfertaRepositorio offerRepository,
            SheetImportRepository imports) {
        this.analyzer = analyzer;
        this.offers = offers;
        this.offerRepository = offerRepository;
        this.imports = imports;
    }

    /** What the import would do. Saves nothing. */
    @Transactional(readOnly = true)
    public Report preview(int userId, String fileName, String content) {
        return run(userId, fileName, content, false);
    }

    /** Imports the sheet and keeps a copy of the file. All or nothing. */
    @Transactional
    public Report importSheet(int userId, String fileName, String content) {
        return run(userId, fileName, content, true);
    }

    public List<SheetImportRepository.ImportSummary> history(int userId) {
        return imports.list(userId);
    }

    private Report run(int userId, String fileName, String content, boolean save) {
        SheetParser.Parsed parsed = SheetParser.parse(content);
        if (parsed.error() != null) {
            throw new PeticionInvalida(parsed.error());
        }
        List<RowResult> results = new ArrayList<>();
        Set<String> seenUrls = new HashSet<>();
        Set<String> seenHashes = new HashSet<>();
        for (SheetRow row : parsed.rows()) {
            results.add(save ? importRow(userId, row, seenUrls, seenHashes) : previewRow(userId, row, seenUrls, seenHashes));
        }
        int newOffers = count(results, Outcome.NEW);
        int duplicates = count(results, Outcome.DUPLICATE);
        int repeated = count(results, Outcome.REPEATED_IN_FILE);
        int excluded = count(results, Outcome.EXCLUDED);
        int invalid = count(results, Outcome.INVALID);
        int states = (int) results.stream().filter(RowResult::stateApplies).count();
        Long importId = null;
        if (save) {
            importId = imports.save(userId, fileName, content, results.size(), newOffers, duplicates + repeated,
                    excluded + invalid, states);
        }
        return new Report(fileName, results.size(), newOffers, duplicates, repeated, excluded, invalid, states, importId,
                results);
    }

    private static int count(List<RowResult> results, Outcome outcome) {
        return (int) results.stream().filter(r -> r.outcome() == outcome).count();
    }

    // ------------------------------------------------------------------ preview

    private RowResult previewRow(int userId, SheetRow row, Set<String> seenUrls, Set<String> seenHashes) {
        String invalid = invalidReason(row);
        if (invalid != null) {
            return result(row, Outcome.INVALID, invalid, null, null, false, null);
        }
        OfertaEntrada entry = entry(row);
        if (repeated(entry, seenUrls, seenHashes)) {
            return result(row, Outcome.REPEATED_IN_FILE, "Repetida más arriba en la hoja", null, null, false, null);
        }
        ResultadoAnalisis analysis = analyzer.analizar(userId, entry, hint(row));
        if (analysis.excluida()) {
            return result(row, Outcome.EXCLUDED, readable(analysis.motivosExclusion()), null, null, false, null);
        }
        OfertaAnalizada a = analysis.oferta().orElseThrow();
        EstadoOferta target = targetState(row.state());
        var existing = offerRepository.buscarDuplicado(userId, a.urlNormalizada(), a.hashDedup());
        if (existing.isPresent()) {
            EstadoOferta current = imports.state(userId, existing.get());
            boolean applies = target != null && waitingForReview(current) && current != target;
            return result(row, Outcome.DUPLICATE, "Ya la tenías (#" + existing.get() + ", " + current + ")", a, target,
                    applies, existing.get());
        }
        return result(row, Outcome.NEW, null, a, target, target != null, null);
    }

    // ------------------------------------------------------------------- import

    private RowResult importRow(int userId, SheetRow row, Set<String> seenUrls, Set<String> seenHashes) {
        String invalid = invalidReason(row);
        if (invalid != null) {
            return result(row, Outcome.INVALID, invalid, null, null, false, null);
        }
        OfertaEntrada entry = entry(row);
        if (repeated(entry, seenUrls, seenHashes)) {
            return result(row, Outcome.REPEATED_IN_FILE, "Repetida más arriba en la hoja", null, null, false, null);
        }
        CategoryHint hint = hint(row);
        ResultadoRegistro r = offers.registrar(userId, entry, new OfertaRepositorio.DatosEnvio(channel(row.url()).name(), null,
                null, publishedDate(row.comments()), true), hint);
        if (r.resultado() == ResultadoRegistro.Tipo.EXCLUIDA) {
            return result(row, Outcome.EXCLUDED, readable(r.motivos()), null, null, false, null);
        }
        // Analysed again only to show category, language and score in the report (nothing is saved by this).
        OfertaAnalizada a = analyzer.analizar(userId, entry, hint).oferta().orElseThrow();
        EstadoOferta target = targetState(row.state());
        EstadoOferta current = imports.state(userId, r.id());
        boolean applies = target != null && waitingForReview(current) && current != target;
        if (applies) {
            offers.cambiarEstado(userId, r.id(), target, "Estado copiado de tu hoja: " + row.state()
                    + (row.date().isBlank() ? "" : " (fecha en la hoja: " + row.date() + ")"),
                    target == EstadoOferta.DESCARTADA ? "Descartada en tu hoja" : null);
        }
        boolean created = r.resultado() == ResultadoRegistro.Tipo.CREADA;
        return result(row, created ? Outcome.NEW : Outcome.DUPLICATE,
                created ? null : "Ya la tenías (#" + r.id() + ", " + current + ")", a, target, applies, r.id());
    }

    // ------------------------------------------------------------------ helpers

    private static RowResult result(SheetRow row, Outcome outcome, String reason, OfertaAnalizada a, EstadoOferta target,
            boolean applies, Long offerId) {
        return new RowResult(row.rowNumber(), row.title(), row.company(), row.url(), row.platform(), outcome, reason,
                a == null ? null : a.perfil().name(), a == null ? null : a.idioma().name(),
                a == null ? null : a.score(), a == null ? null : a.nivel().name(),
                a == null ? null : a.esVentaEnFrio(), row.state(), target == null ? null : target.name(), applies, offerId);
    }

    private static boolean waitingForReview(EstadoOferta state) {
        return state == EstadoOferta.DETECTADA || state == EstadoOferta.LISTA_PARA_REVISAR;
    }

    private static boolean repeated(OfertaEntrada entry, Set<String> seenUrls, Set<String> seenHashes) {
        String url = ClaveDeduplicacion.normalizarUrl(entry.url());
        String hash = ClaveDeduplicacion.hash(entry.empresa(), entry.titulo(), entry.portalOrigen());
        boolean repeated = seenUrls.contains(url) || seenHashes.contains(hash);
        seenUrls.add(url);
        seenHashes.add(hash);
        return repeated;
    }

    static String invalidReason(SheetRow row) {
        if (row.title().isBlank() || row.company().isBlank()) {
            return "Falta el puesto o la empresa";
        }
        if (row.url().isBlank()) {
            return "Falta el enlace";
        }
        try {
            URI uri = URI.create(row.url());
            if (!("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null) {
                return "El enlace no es una dirección web";
            }
        } catch (IllegalArgumentException e) {
            return "El enlace no es una dirección web";
        }
        return null;
    }

    /** The sheet row as an offer to analyse. Only what the sheet says: nothing is estimated. */
    static OfertaEntrada entry(SheetRow row) {
        StringBuilder description = new StringBuilder(row.comments());
        if (!row.workMode().isBlank()) {
            description.append("\nModalidad: ").append(row.workMode());
        }
        if (SheetParser.normalize(row.junior()).matches("si|yes")) {
            description.append("\nPuesto junior.");
        }
        String platform = row.platform().isBlank() ? URI.create(row.url()).getHost() : row.platform();
        return new OfertaEntrada(row.url(), platform, row.company(), row.title(), description.toString().strip(), null);
    }

    /** Samuel's category from the sheet: EXPLORAR always wins; the others only when the keywords find nothing. */
    static CategoryHint hint(SheetRow row) {
        String category = SheetParser.normalize(row.category());
        if (EXPLORE_CATEGORIES.contains(category)) {
            return new CategoryHint(Perfil.EXPLORAR, true);
        }
        if (category.equals("dev") || category.startsWith("desarrollo")) {
            return new CategoryHint(Perfil.DEV, false);
        }
        if (category.equals("it") || category.startsWith("it ") || category.startsWith("sistemas")) {
            return new CategoryHint(Perfil.IT, false);
        }
        if (category.startsWith("call center") || category.startsWith("atencion al cliente")) {
            return new CategoryHint(Perfil.CALL_CENTER, false);
        }
        if (category.startsWith("back office") || category.startsWith("backoffice")
                || category.startsWith("administrativ") || category.startsWith("moderacion")) {
            return new CategoryHint(Perfil.BACK_OFFICE, false);
        }
        if (category.startsWith("osint") || category.startsWith("fraude") || category.startsWith("mod ops")) {
            return new CategoryHint(Perfil.MOD_OPS, false);
        }
        return null;
    }

    /** The sheet's "Estado" as a Career Radar state; null when there is nothing to copy ("Por aplicar"). */
    static EstadoOferta targetState(String sheetState) {
        return switch (SheetParser.normalize(sheetState)) {
            case "aplicado", "aplicada" -> EstadoOferta.APLICADA;
            case "no existe", "caducada", "caducado" -> EstadoOferta.CADUCADA;
            case "descartado", "descartada" -> EstadoOferta.DESCARTADA;
            case "rechazado", "rechazada" -> EstadoOferta.RECHAZADA;
            case "en proceso", "entrevista" -> EstadoOferta.ENTREVISTA;
            case "prueba tecnica" -> EstadoOferta.PRUEBA_TECNICA;
            case "oferta" -> EstadoOferta.OFERTA;
            case "contratado", "contratada" -> EstadoOferta.CONTRATADO;
            default -> null;
        };
    }

    static CanalEnvio channel(String url) {
        String host = URI.create(url).getHost().toLowerCase(Locale.ROOT);
        boolean ats = ATS_DOMAINS.stream().anyMatch(d -> host.equals(d) || host.endsWith("." + d));
        return ats ? CanalEnvio.ATS_EXTERNO : CanalEnvio.PORTAL_INTERNO;
    }

    static LocalDate publishedDate(String comments) {
        Matcher m = PUBLISHED.matcher(comments);
        if (!m.find()) {
            return null;
        }
        try {
            return LocalDate.of(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)));
        } catch (java.time.DateTimeException e) {
            return null;
        }
    }

    /** "SIN_PERFIL: no encaja..." -> "sin categoría"; "DOMINIO_BLOQUEADO: talent.com" -> "dominio bloqueado: talent.com". */
    static String readable(List<String> reasons) {
        if (reasons == null || reasons.isEmpty()) {
            return "otro motivo";
        }
        String first = reasons.getFirst();
        int colon = first.indexOf(':');
        String code = colon < 0 ? first : first.substring(0, colon);
        String detail = colon < 0 ? "" : first.substring(colon + 1).strip();
        return switch (code.strip()) {
            case "SIN_PERFIL" -> "sin categoría";
            case "CATEGORIA_INACTIVA" -> "categoría desactivada: " + detail;
            case "DOMINIO_BLOQUEADO" -> "dominio bloqueado: " + detail;
            default -> first;
        };
    }
}
