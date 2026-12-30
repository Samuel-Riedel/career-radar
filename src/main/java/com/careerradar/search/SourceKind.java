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
    LEVER("Lever", CanalEnvio.ATS_EXTERNO, true),
    /**
     * Get on Board public API (no key; its robots.txt allows search use). Keyword search with
     * no place parameter, mostly Latin America, so it is location-filtered like a company board.
     */
    GETONBRD("Get on Board", CanalEnvio.PORTAL_INTERNO, false),
    /**
     * InfoJobs official API (https://developer.infojobs.net): free app credentials (client id and
     * secret), never the candidate account's password. Keyword search plus a province.
     */
    INFOJOBS("InfoJobs", CanalEnvio.PORTAL_INTERNO, false),
    /** Public Ashby job board of one company (Ashby's documented job posting API, no key). */
    ASHBY("Ashby", CanalEnvio.ATS_EXTERNO, true),
    /**
     * Feina Activa (SOC, Generalitat de Catalunya) through its official open-data XML file. Words that
     * must start a word of the title, plus an optional municipality.
     */
    FEINA_ACTIVA("Feina Activa", CanalEnvio.PORTAL_INTERNO, false);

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

    /** The target is a company board slug (Greenhouse, Lever) rather than keywords. */
    public boolean companyBoard() {
        return companyBoard;
    }

    /** Only Adzuna, Jooble, InfoJobs and Feina Activa take a place; the rest ignore the location column. */
    public boolean acceptsLocation() {
        return this == ADZUNA || this == JOOBLE || this == INFOJOBS || this == FEINA_ACTIVA;
    }

    /**
     * Sources that are not limited to a place by their API list offers from everywhere, so
     * they are kept only when the location is Barcelona, Spain, remote or the user's city (see {@link LocationFilter}).
     */
    public boolean filtersByLocation() {
        return !acceptsLocation();
    }
}
