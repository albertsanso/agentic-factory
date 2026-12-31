package dev.asf.workmanagement.core.domain.model;

public enum SearchState {
    WAITING,
    FOUND,
    NOT_FOUND,
    /** It could not be searched completely: never taken for a repository without a match. */
    UNKNOWN
}
