package com.careerradar.search;

import java.time.LocalDate;

/**
 * An offer as a source returned it, already reduced to plain text. Nothing here is guessed:
 * a field the API does not give stays null.
 *
 * @param sourceDomain domain of the original site, when the API says it (Jooble's "source");
 *                     checked against the blocked-domain list
 */
public record FoundJob(
        String url,
        String company,
        String title,
        String description,
        String location,
        String applyUrl,
        LocalDate published,
        String sourceDomain) {
}
