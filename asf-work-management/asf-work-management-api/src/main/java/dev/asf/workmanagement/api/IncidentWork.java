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
}
