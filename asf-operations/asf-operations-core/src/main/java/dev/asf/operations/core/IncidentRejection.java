package dev.asf.operations.core;

/** Why a person could not act on an incident. */
public record IncidentRejection(Kind kind, String message) {

    public enum Kind {
        UNKNOWN,
        NOT_ALLOWED,
        REFUSED
    }
}
