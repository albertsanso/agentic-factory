package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.WorkItemId;
import java.util.Optional;

/** The work item in which an incident is analysed, which the factory requests. */
public interface IncidentWork {

    /**
     * Creates it, for the code of {@code commit}; its first stage starts once the incident is prepared. Answers the
     * reason if there is none, and nothing if it is there, also when this is repeated.
     */
    Optional<String> open(WorkItemId id, String repository, String commit, String description);

    /** Either the new work item or why there is none. */
    record Hotfix(WorkItemId workItemId, String refusal) {}

    /** Submits ordinary work in the name of {@code requester}, with every right, stage and gate of any other. */
    default Hotfix hotfix(String requester, String repository, String text, String urgentReason) {
        throw new UnsupportedOperationException();
    }
}
