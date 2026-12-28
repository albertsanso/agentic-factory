package dev.asf.preview.core.domain.model;

/** A preview counts against the limit, and is the only one of its work item, while {@link #isLive}. */
public enum PreviewState {
    STARTING,
    RUNNING,
    FAILED,
    ENDING,
    ENDED;

    public boolean isLive() {
        return this == STARTING || this == RUNNING;
    }
}
