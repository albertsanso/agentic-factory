package dev.asf.operations.core;

/** Why a runbook was not published or approved. */
public record RunbookRejection(Kind kind, String message) {

    public enum Kind {
        NOT_ALLOWED,
        UNKNOWN,
        INCOMPLETE,
        CHANGED
    }
}
