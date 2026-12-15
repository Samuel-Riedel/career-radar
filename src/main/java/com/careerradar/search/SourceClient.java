package com.careerradar.search;

import java.util.List;

/** Reads one kind of source. Implementations never log in and never touch candidate accounts. */
public interface SourceClient {

    SourceKind kind();

    /** False when a needed API key is missing: the source is skipped with status NO_KEY. */
    boolean configured();

    List<FoundJob> fetch(JobSource source) throws SourceException;
}
