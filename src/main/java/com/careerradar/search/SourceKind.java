package com.careerradar.search;

import com.careerradar.dominio.CanalEnvio;

/**
 * Where offers are fetched from. Only public or official APIs: none of them uses Samuel's
 * candidate accounts, logs in anywhere or scrapes pages.
 */
public enum SourceKind {
    /** Adzuna search API (needs a free developer app id + key). */
    ADZUNA("Adzuna", CanalEnvio.PORTAL_INTERNO, false),
    /** Jooble search API (needs a free developer key). */
    JOOBLE("Jooble", CanalEnvio.PORTAL_INTERNO, false),
    /** Public Greenhouse job board of one company (no key). */
    GREENHOUSE("Greenhouse", CanalEnvio.ATS_EXTERNO, true),
    /** Public Lever job board of one company (no key). */
    LEVER("Lever", CanalEnvio.ATS_EXTERNO, true);

    private final String portalName;
    private final CanalEnvio channel;
    private final boolean companyBoard;

    SourceKind(String portalName, CanalEnvio channel, boolean companyBoard) {
        this.portalName = portalName;
        this.channel = channel;
        this.companyBoard = companyBoard;
    }

    /** Value stored in ofertas.portal_origen. */
    public String portalName() {
        return portalName;
    }

    public CanalEnvio channel() {
        return channel;
    }

    /**
     * Company boards list every office worldwide, so their offers are kept only when the
     * location is Barcelona, Spain or remote (see {@link LocationFilter}). Keyword searches
     * are already limited to a place by the API.
     */
    public boolean companyBoard() {
        return companyBoard;
    }
}
