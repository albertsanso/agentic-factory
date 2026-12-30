package dev.asf.changedelivery.core;

/** Why a release cannot be prepared or changed, in words for the person who asked. */
public class ReleaseRefusedException extends RuntimeException {

    public enum Reason {
        NOT_FOUND,
        INVALID,
        /** The state of the project or the release does not allow it. */
        CONFLICT,
        /** The person may not decide this. */
        FORBIDDEN
    }

    private final Reason reason;

    public ReleaseRefusedException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public static ReleaseRefusedException invalid(String message) {
        return new ReleaseRefusedException(Reason.INVALID, message);
    }

    public static ReleaseRefusedException conflict(String message) {
        return new ReleaseRefusedException(Reason.CONFLICT, message);
    }

    public static ReleaseRefusedException forbidden(String message) {
        return new ReleaseRefusedException(Reason.FORBIDDEN, message);
    }

    public Reason reason() {
        return reason;
    }
}
