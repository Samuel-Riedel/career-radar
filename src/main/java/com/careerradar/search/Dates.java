package com.careerradar.search;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;

final class Dates {

    static final ZoneId MADRID = ZoneId.of("Europe/Madrid");

    private Dates() {
    }

    /** ISO date or date-time ("2026-12-10", "2026-12-10T08:00:00Z", "2026-12-10T08:00:00.000-05:00"); null if unreadable. */
    static LocalDate iso(String value) {
        if (value == null) {
            return null;
        }
        try {
            return OffsetDateTime.parse(value).atZoneSameInstant(MADRID).toLocalDate();
        } catch (DateTimeParseException e) {
            try {
                return LocalDate.parse(value.length() >= 10 ? value.substring(0, 10) : value);
            } catch (DateTimeParseException e2) {
                return null;
            }
        }
    }

    static LocalDate epochMillis(long millis) {
        return millis <= 0 ? null : Instant.ofEpochMilli(millis).atZone(MADRID).toLocalDate();
    }
}
