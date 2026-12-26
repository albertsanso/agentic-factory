package dev.asf.agentexecution.core;

/** Why an approval or a withdrawal is refused. */
public record ExternalToolRejection(Kind kind, String message) {

    public enum Kind {
        /** The person may not decide this. */
        NOT_ALLOWED,
        /** The request lacks something. */
        INCOMPLETE,
        /** No configured tool of that name was seen, or there is nothing to withdraw. */
        UNKNOWN_TOOL,
        /** The tool or its definition does not allow it. */
        REFUSED
    }
}
