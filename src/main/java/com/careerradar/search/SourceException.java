package com.careerradar.search;

/** A source could not be read. blocked = the site said "too many requests" or "forbidden": stop, never retry around it. */
public class SourceException extends Exception {

    private final boolean blocked;

    public SourceException(String message, boolean blocked) {
        super(message);
        this.blocked = blocked;
    }

    public SourceException(String message, Throwable cause) {
        super(message, cause);
        this.blocked = false;
    }

    public boolean blocked() {
        return blocked;
    }
}
