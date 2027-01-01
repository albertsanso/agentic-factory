package dev.asf.governance.core;

/** A review that the sample does not accept. */
public class MergeRefusedException extends RuntimeException {

    private final transient MergeRejection rejection;

    public MergeRefusedException(MergeRejection rejection) {
        super(rejection.message());
        this.rejection = rejection;
    }

    public MergeRejection rejection() {
        return rejection;
    }
}
