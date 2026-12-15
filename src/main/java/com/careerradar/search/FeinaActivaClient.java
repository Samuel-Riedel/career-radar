package com.careerradar.search;

import java.io.StringReader;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Feina Activa (SOC, Generalitat de Catalunya) through its official open-data file: the dataset
 * "Portal Feina Activa. Ofertes de feina" on analisi.transparenciacatalunya.cat points to one XML
 * with every published offer, updated daily. One download serves every Feina Activa search of a run
 * (it is kept for {@value #CACHE_MINUTES} minutes); the offer pages are never read.
 * <p>
 * A search is words that must each start a word of the title ("informat" finds "Informàtic/a" and
 * "Informático/a"), case and accents ignored, plus an optional municipality ("Barcelona"; empty = all
 * of Catalonia). The salary fields are the gross monthly range the offer page shows as "Salario
 * mensual bruto", so they are written as such and the salary reader annualises them (x 12).
 * Contract and working-day values are in Catalan and are written in Spanish, word for word.
 */
@Component
class FeinaActivaClient implements SourceClient {

    static final int CACHE_MINUTES = 60;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Pattern MONTHS = Pattern.compile("\\((\\d+) mesos?\\)");
    private static final Pattern PART_TIME = Pattern.compile("(?i)jornada parcial[^(]*\\((\\d+(?:[.,]\\d+)?) hores");

    private final PoliteHttp http;
    private final String url;
    private List<Map<String, String>> cached;
    private long cachedAt;

    FeinaActivaClient(PoliteHttp http,
            @Value("${career-radar.search.feinaactiva.url:https://feinaactiva.gencat.cat/api/offers/offers-xml}") String url) {
        this.http = http;
        this.url = url;
    }

    @Override
    public SourceKind kind() {
        return SourceKind.FEINA_ACTIVA;
    }

    @Override
    public boolean configured() {
        return true;
    }

    @Override
    public List<FoundJob> fetch(JobSource source) throws SourceException {
        List<String> words = words(source.target());
        if (words.isEmpty()) {
            return List.of();
        }
        String municipality = source.location() == null || source.location().isBlank() ? null : plain(source.location());
        List<FoundJob> jobs = new ArrayList<>();
        for (Map<String, String> ad : offers()) {
            if (matches(ad.get("title"), words)
                    && (municipality == null || municipality.equals(plain(ad.getOrDefault("city", ""))))) {
                jobs.add(toJob(ad));
            }
        }
        return jobs;
    }

    /** The parsed file, downloaded at most once per {@value #CACHE_MINUTES} minutes. */
    private synchronized List<Map<String, String>> offers() throws SourceException {
        if (cached == null || System.currentTimeMillis() - cachedAt > CACHE_MINUTES * 60_000L) {
            cached = parse(http.getText(url, "application/xml"));
            cachedAt = System.currentTimeMillis();
        }
        return cached;
    }

    /** Every {@code <ad>} as field name -> text. External entities and DTDs are refused. */
    static List<Map<String, String>> parse(String xml) throws SourceException {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        List<Map<String, String>> ads = new ArrayList<>();
        try {
            XMLStreamReader r = factory.createXMLStreamReader(new StringReader(xml));
            Map<String, String> ad = null;
            while (r.hasNext()) {
                int event = r.next();
                if (event == XMLStreamReader.START_ELEMENT) {
                    if ("ad".equals(r.getLocalName())) {
                        ad = new HashMap<>();
                    } else if (ad != null) {
                        String name = r.getLocalName();
                        String value = r.getElementText().strip();
                        if (!value.isEmpty()) {
                            ad.put(name, value);
                        }
                    }
                } else if (event == XMLStreamReader.END_ELEMENT && "ad".equals(r.getLocalName()) && ad != null) {
                    if (!"PUBLISHED".equals(ad.getOrDefault("status", "PUBLISHED")) || ad.get("url") == null) {
                        ad = null;
                        continue;
                    }
                    ads.add(ad);
                    ad = null;
                }
            }
        } catch (XMLStreamException | RuntimeException e) {
            throw new SourceException("El archivo de Feina Activa no es XML válido", e);
        }
        return ads;
    }

    static FoundJob toJob(Map<String, String> ad) {
        StringBuilder text = new StringBuilder();
        append(text, null, ad.get("content"));
        append(text, "Experiencia", ad.get("experience"));
        append(text, "Requisitos", ad.get("requirements"));
        append(text, "Estudios", ad.get("studies"));
        append(text, "Contrato", contract(ad.get("contract")));
        append(text, "Jornada", workday(ad.get("workingHours")));
        append(text, "Salario", salary(ad.get("salaryMin"), ad.get("salaryMax")));
        String body = text.toString().strip();
        return new FoundJob(ad.get("url"), ad.get("company"), ad.get("title"), body.isEmpty() ? null : body,
                location(ad.get("city"), ad.get("region")), ad.get("url"), date(ad.get("date")), null);
    }

    /** "Contracte laboral indefinit" -> "Contrato indefinido"; "temporal (6 mesos)" -> "Contrato temporal (6 meses)". */
    static String contract(String value) {
        if (value == null) {
            return null;
        }
        String v = value.toLowerCase(Locale.ROOT);
        if (v.contains("indefinit")) {
            return "Contrato indefinido";
        }
        if (v.contains("temporal")) {
            Matcher m = MONTHS.matcher(v);
            return m.find() ? "Contrato temporal (" + m.group(1) + " meses)" : "Contrato temporal";
        }
        if (v.contains("mercantil")) {
            return "Contrato mercantil (autónomo)";
        }
        return null; // "indiferent": not stated
    }

    /** "Jornada completa" / "intensiva" stay; "Jornada parcial (20 hores - jornada setmanal)" -> "Jornada parcial (20 horas semanales)". */
    static String workday(String value) {
        if (value == null) {
            return null;
        }
        String v = value.toLowerCase(Locale.ROOT);
        if (v.contains("completa")) {
            return "Jornada completa";
        }
        if (v.contains("intensiva")) {
            return "Jornada intensiva";
        }
        if (v.contains("parcial")) {
            Matcher m = PART_TIME.matcher(value);
            return m.find() ? "Jornada parcial (" + m.group(1) + " horas semanales)" : "Jornada parcial";
        }
        return null; // "Jornada indiferent"
    }

    /** "1500", "1600" -> "1500 - 1600 € brutos al mes" (the offer page calls it "Salario mensual bruto"). */
    static String salary(String min, String max) {
        if (min == null && max == null) {
            return null;
        }
        if (min == null || max == null || min.equals(max)) {
            return (min != null ? min : max) + " € brutos al mes";
        }
        return min + " - " + max + " € brutos al mes";
    }

    static String location(String city, String region) {
        String c = titleCase(city);
        String r = titleCase(region);
        if (c == null) {
            return r;
        }
        return r == null || r.equalsIgnoreCase(c) ? c : c + ", " + r;
    }

    /** Each search word must start a word of the title. */
    static boolean matches(String title, List<String> words) {
        if (title == null) {
            return false;
        }
        String t = " " + plain(title).replaceAll("[^a-z0-9]+", " ") + " ";
        return words.stream().allMatch(w -> t.contains(" " + w));
    }

    static List<String> words(String target) {
        String p = plain(target == null ? "" : target).replaceAll("[^a-z0-9]+", " ").strip();
        return p.isEmpty() ? List.of() : List.of(p.split(" "));
    }

    static String plain(String s) {
        return Normalizer.normalize(s.strip().toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    private static String titleCase(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        StringBuilder out = new StringBuilder();
        for (String part : s.strip().toLowerCase(Locale.ROOT).split(" ")) {
            if (!part.isEmpty()) {
                out.append(out.isEmpty() ? "" : " ").append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
            }
        }
        return out.toString();
    }

    private static LocalDate date(String value) {
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value, DATE);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static void append(StringBuilder text, String label, String value) {
        if (value != null) {
            text.append(label == null ? "" : label + ": ").append(value).append('\n');
        }
    }
}
