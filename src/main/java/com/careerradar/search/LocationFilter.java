package com.careerradar.search;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * For company boards (which list every office in the world): keep only what can matter here,
 * Barcelona, anywhere in Spain, remote or the city of the user. The analyser then decides the exact work mode and score.
 */
final class LocationFilter {

    private static final Pattern KEEP = Pattern.compile(
            "\\b(barcelona|catalonia|catalunya|cataluna|spain|espana|remote|remoto|teletrabajo|anywhere|worldwide|emea|europe)\\b");

    private LocationFilter() {
    }

    /** @param city the user's city, normalised ("" if none): boards often write "Zaragoza" without the country */
    static boolean relevant(String location, String city) {
        if (location == null || location.isBlank()) {
            return false;
        }
        String plain = Normalizer.normalize(location, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        return KEEP.matcher(plain).find()
                || !city.isEmpty() && (" " + plain.replaceAll("[^a-z0-9]+", " ").strip() + " ").contains(" " + city + " ");
    }
}
