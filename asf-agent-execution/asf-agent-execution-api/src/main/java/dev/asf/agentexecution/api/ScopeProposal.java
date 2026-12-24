package dev.asf.agentexecution.api;

import java.util.List;

/**
 * What an agent proposed for the scope of an iteration: about each requirement that it was given, whether it serves the
 * goal, and how to split it. All texts are what an agent wrote.
 */
public record ScopeProposal(String summary, List<Judged> requirements) {

    public ScopeProposal {
        requirements = List.copyOf(requirements);
    }

    /** {@code workItems} is empty for a requirement that does not serve the goal or was split already. */
    public record Judged(int requirement, boolean servesGoal, String reason, List<WorkItem> workItems) {

        public Judged {
            workItems = List.copyOf(workItems);
        }
    }

    public record WorkItem(
            String id, String title, String description, List<String> criteria, List<String> dependsOn) {

        public WorkItem {
            criteria = List.copyOf(criteria);
            dependsOn = List.copyOf(dependsOn);
        }
    }
}
