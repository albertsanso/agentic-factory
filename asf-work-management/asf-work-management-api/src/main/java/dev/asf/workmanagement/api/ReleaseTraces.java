package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

/**
 * Read-only, for releases of another context: why each of many work items was done. It checks no access, so whoever asks
 * shows the answer only to those who may see the project.
 */
public interface ReleaseTraces {

    /** One for each of these work items that exists, in one call. */
    List<Trace> of(Collection<WorkItemId> workItemIds);

    /**
     * {@code urgentReason} is null unless the requester said that the work could not wait, {@code requirement} is null
     * for work that people asked for by itself, and {@code iteration} unless one started it.
     */
    record Trace(
            WorkItemId workItemId,
            String description,
            String requester,
            String urgentReason,
            Requirement requirement,
            Iteration iteration) {}

    /** The criteria are those that the work item serves, of the version that it implements. */
    record Requirement(int number, int version, String title, String slice, List<Criterion> criteria) {

        public Requirement {
            criteria = List.copyOf(criteria);
        }
    }

    record Criterion(String id, String text) {}

    /** The decisions about the scope of the iteration, and about changes of it that concern the requirement. */
    record Iteration(int number, List<Decision> scopeDecisions) {

        public Iteration {
            scopeDecisions = List.copyOf(scopeDecisions);
        }
    }

    /** {@code meaning} is what a signed approval says, and null without a signature. */
    record Decision(String role, String person, boolean approved, Instant decidedAt, String meaning) {}
}
