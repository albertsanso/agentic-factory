package dev.asf.governance.core;

/**
 * A decision that the gate does not allow. It is no {@code IllegalStateException} or
 * {@code IllegalArgumentException}, which Spring would translate on the way out of the repository.
 */
public class GateRejectedException extends RuntimeException {

    private final GateRejection rejection;

    public GateRejectedException(GateRejection rejection) {
        super(rejection.message());
        this.rejection = rejection;
    }

    public GateRejection rejection() {
        return rejection;
    }
}
