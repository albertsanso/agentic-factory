package dev.asf.quality.core.domain.model;

public enum VerificationStatus {
    PENDING,
    RUNNING,
    PASSED,
    FAILED,
    BROKEN,
    WITHDRAWN;

    public boolean ended() {
        return this != PENDING && this != RUNNING;
    }
}
