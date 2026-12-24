package dev.asf.agentexecution.core;

import java.util.List;

/** What an agent proposed for the scope of an iteration. */
public record ScopeProposalDetails(String summary, List<Judged> requirements) {

    public ScopeProposalDetails {
        requirements = List.copyOf(requirements);
    }

    /** {@code workItems} is empty for a requirement that is not to be split. */
    public record Judged(int requirement, boolean servesGoal, String reason, List<Item> workItems) {

        public Judged {
            workItems = List.copyOf(workItems);
        }
    }

    public record Item(
            String id, String title, String description, List<String> criteria, List<String> dependsOn) {

        public Item {
            criteria = List.copyOf(criteria);
            dependsOn = List.copyOf(dependsOn);
        }
    }

    /**
     * A requirement that the agent was given. {@code open} are the criteria that its work items must serve, out of
     * {@code criteria}; {@code split} says that it was split already.
     */
    public record Candidate(int requirement, List<String> criteria, List<String> open, boolean split) {

        public Candidate {
            criteria = List.copyOf(criteria);
            open = List.copyOf(open);
        }
    }
}
