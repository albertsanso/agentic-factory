package dev.asf.changedelivery.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Notes that an agent was asked to draft for a release, offered next to its own. Its ID is that of the run.
 * {@code text} is null until it is ready, and {@code mentioned} are the work items that its entries name.
 * {@code failure} says why there is none.
 */
public record ReleaseDraft(
        UUID id,
        String project,
        int number,
        String requestedBy,
        Instant requestedAt,
        State state,
        String text,
        List<WorkItemId> mentioned,
        String failure) {

    public enum State {
        RUNNING,
        READY,
        FAILED
    }

    public ReleaseDraft {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(project, "project must not be null");
        Objects.requireNonNull(state, "state must not be null");
        mentioned = List.copyOf(mentioned);
    }

    public static ReleaseDraft requested(UUID id, String project, int number, String person, Instant at) {
        return new ReleaseDraft(id, project, number, person, at, State.RUNNING, null, List.of(), null);
    }

    public ReleaseDraft ready(String written, List<WorkItemId> named) {
        return new ReleaseDraft(id, project, number, requestedBy, requestedAt, State.READY, written, named, null);
    }

    public ReleaseDraft failed(String why) {
        return new ReleaseDraft(id, project, number, requestedBy, requestedAt, State.FAILED, null, List.of(), why);
    }
}
