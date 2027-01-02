package dev.asf.operations.api;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** For telling people that an action did not surely start. */
public interface ActionOutcomes {

    Optional<Outcome> find(UUID incidentId, Set<String> users);

    /** {@code action} is the title that the runbook gives it; {@code tell} are those on call. */
    record Outcome(String repository, String project, String action, String state, Set<String> tell) {

        public Outcome {
            tell = Set.copyOf(tell);
        }
    }
}
