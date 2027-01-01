package com.careerradar.analytics;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.careerradar.analytics.Analytics.Count;
import com.careerradar.analytics.Analytics.Technology;

/**
 * What the job ads ask for: plain counts of the user's stored offers in a period. One ad counts once, whatever its
 * state now. What an ad does not say is counted apart ("not stated"), never guessed.
 *
 * @param since          when the first offer was stored, or null if there are none (whatever the filters)
 * @param totalOffers    offers in the period and category
 * @param junior         of those, junior or without experience
 * @param remoteSpain    of those, fully remote within Spain
 * @param withSalary     of those, with a published salary
 * @param jobGroups      kinds of job read from the title; an ad can be in several
 * @param otherJobs      ads whose title fits no kind of job
 * @param technologies   most requested tools; an ad can ask for several
 * @param noTechnology   ads that name no known tool
 * @param weeks          offers stored per week and category, newest week first; the filters do not change it
 */
public record Market(
        LocalDateTime since,
        long totalOffers,
        long junior,
        long remoteSpain,
        long withSalary,
        List<Count> categories,
        List<Count> jobGroups,
        long otherJobs,
        List<Technology> technologies,
        long noTechnology,
        List<Count> places,
        List<Count> levels,
        List<Count> contracts,
        List<Count> languages,
        List<Count> portals,
        List<Week> weeks) {

    /** Periods counted back from now, by the date the offer entered Career Radar. */
    public enum Period {
        LAST_7_DAYS("INTERVAL '7 days'"), LAST_30_DAYS("INTERVAL '30 days'"), LAST_3_MONTHS("INTERVAL '3 months'"), ALL(null);

        /** SQL interval, or null for no limit. */
        final String interval;

        Period(String interval) {
            this.interval = interval;
        }
    }

    /** @param monday first day of the week */
    public record Week(LocalDate monday, long total, List<Count> categories) {
    }
}
