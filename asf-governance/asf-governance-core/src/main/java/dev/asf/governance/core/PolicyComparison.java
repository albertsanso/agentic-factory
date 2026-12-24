package dev.asf.governance.core;

import dev.asf.governance.core.domain.model.PolicyDecision;
import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;

/**
 * What another policy version would say about the examples of both and about past changes: how many of each were
 * compared, and those that come out differently. Both sides follow from the rules alone. {@code raisedByAgents} counts
 * the compared changes whose tier an agent had raised, which is left out. {@code workItemDifferences} is empty for
 * somebody who may only know how many work items differ, {@code differingWorkItems}.
 */
public record PolicyComparison(
        PolicyVersion active,
        PolicyVersion compared,
        int examples,
        int workItems,
        int raisedByAgents,
        List<ExampleDifference> exampleDifferences,
        int differingWorkItems,
        List<WorkItemDifference> workItemDifferences) {

    public PolicyComparison {
        exampleDifferences = List.copyOf(exampleDifferences);
        workItemDifferences = List.copyOf(workItemDifferences);
    }

    /** For somebody who does not see the work of every project. */
    public PolicyComparison withoutWorkItems() {
        return new PolicyComparison(
                active, compared, examples, workItems, raisedByAgents, exampleDifferences, differingWorkItems, List.of());
    }

    /** An example that the version {@code of} holds. */
    public record ExampleDifference(PolicyVersion of, String name, Difference difference) {}

    /** {@code raisedByAgent} says that an agent had raised the tier of this change above that of the rules. */
    public record WorkItemDifference(WorkItemId workItemId, boolean raisedByAgent, Difference difference) {}

    /** {@code weaker} if the tier is lower or a required role is missing. */
    public record Difference(Result active, Result compared, boolean weaker) {

        static Difference of(PolicyDecision active, PolicyDecision compared) {
            return new Difference(
                    Result.of(active),
                    Result.of(compared),
                    !compared.tier().atLeast(active.tier())
                            || !compared.requiredRoles().containsAll(active.requiredRoles()));
        }

        boolean exists() {
            return !active.equals(compared);
        }
    }

    public record Result(RiskTier tier, List<String> requiredRoles) {

        static Result of(PolicyDecision decision) {
            return new Result(decision.tier(), decision.requiredRoles());
        }
    }
}
