package dev.asf.workmanagement.core.domain.model;

import java.util.List;

/**
 * A requirement that the agent judges, in the version that it was given. {@code open} are the criteria that nothing
 * covers yet; {@code split} says that its work items are known.
 */
public record ProposalCandidate(int requirement, int version, List<String> criteria, List<String> open, boolean split) {

    public ProposalCandidate {
        criteria = List.copyOf(criteria);
        open = List.copyOf(open);
    }
}
