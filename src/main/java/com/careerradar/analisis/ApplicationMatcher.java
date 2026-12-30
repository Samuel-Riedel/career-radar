package com.careerradar.analisis;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Compares an offer with one the user already applied to, so they do not apply twice to the same job seen on another
 * portal. It only warns: titles and company names are written differently everywhere, so the user always decides.
 */
public final class ApplicationMatcher {

    /** From strongest to weakest. */
    public enum Match {
        /** Same company and a similar title. */
        SAME_JOB,
        /** Same title, but one of the two offers does not say the real company (job aggregators, "confidential"). */
        POSSIBLE,
        /** Another job in the same company. */
        SAME_COMPANY
    }

    /** Words that do not tell one company from another. */
    private static final Set<String> COMPANY_NOISE = Set.of("the", "grupo", "group", "sl", "slu", "sa", "sau", "srl", "ltd", "limited",
            "inc", "gmbh", "ett", "espana", "spain", "uk", "de", "del", "indeed", "infojobs", "linkedin");
    /** Names portals use when they hide the company, or their own name instead of it. */
    private static final Set<String> HIDDEN_COMPANY = Set.of("empresa", "confidencial", "confidential", "jobleads", "oficina", "consultoria");

    /** Words of a title about the ad, the place or the working day, not about the job. */
    private static final Set<String> TITLE_NOISE = Set.of("de", "del", "la", "el", "en", "con", "para", "por", "the", "and", "of", "for",
            "to", "in", "with", "div", "all", "genders", "remote", "remoto", "remota", "teletrabajo", "hibrido", "hybrid", "presencial",
            "onsite", "barcelona", "madrid", "bilbao", "spain", "espana", "media", "completa", "parcial", "jornada", "temporal",
            "sustitucion", "semanales");

    private ApplicationMatcher() {
    }

    public static Optional<Match> compare(String company, String title, String appliedCompany, String appliedTitle) {
        List<String> a = company(company);
        List<String> b = company(appliedCompany);
        Set<String> t = title(title);
        Set<String> u = title(appliedTitle);
        if (hidden(a) || hidden(b)) {
            return t.size() >= 3 && t.equals(u) ? Optional.of(Match.POSSIBLE) : Optional.empty();
        }
        // "RAS Interim" and "RAS Interim - RAS Tempo", "Crit" and "Crit Interim".
        boolean related = startsWith(a, b) || startsWith(b, a);
        if (related && similar(t, u)) {
            return Optional.of(Match.SAME_JOB);
        }
        return a.equals(b) ? Optional.of(Match.SAME_COMPANY) : Optional.empty();
    }

    /** At least three quarters of the words of the shorter title are in the other one, and never just one word. */
    private static boolean similar(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return false;
        }
        Set<String> common = new HashSet<>(a);
        common.retainAll(b);
        return a.equals(b) || common.size() >= 2 && common.size() * 4 >= Math.min(a.size(), b.size()) * 3;
    }

    private static boolean hidden(List<String> company) {
        return company.isEmpty() || HIDDEN_COMPANY.contains(company.getFirst());
    }

    private static boolean startsWith(List<String> longer, List<String> shorter) {
        return longer.size() >= shorter.size() && longer.subList(0, shorter.size()).equals(shorter);
    }

    private static List<String> company(String name) {
        List<String> words = new ArrayList<>(words(name));
        words.removeIf(w -> w.length() < 2 || COMPANY_NOISE.contains(w));
        return words;
    }

    private static Set<String> title(String title) {
        Set<String> words = new LinkedHashSet<>();
        for (String w : words(title)) {
            if (w.length() > 1 && !TITLE_NOISE.contains(w) && !w.matches("\\d+h?")) {
                words.add(root(w));
            }
        }
        return words;
    }

    /** Same root for "administrativo", "administrativa" and "administrativos". */
    private static String root(String word) {
        return word.length() <= 4 ? word : word.replaceAll("s$", "").replaceAll("[aeo]$", "");
    }

    private static List<String> words(String text) {
        String plain = Texto.palabras(text).strip();
        return plain.isEmpty() ? List.of() : Arrays.asList(plain.split(" "));
    }
}
