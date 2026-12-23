package dev.asf.orchestrator.core.domain.model;

import java.util.List;

/**
 * The latest specification of a work item, as one run is told of it: {@code approved} by its requester for every stage
 * after that of the specification, and otherwise the last version of the agent that is asked for the next one.
 */
public record IntentSpecification(
        boolean approved,
        String summary,
        List<Criterion> criteria,
        List<String> assumptions,
        List<String> outOfScope,
        String designNotes) {

    public IntentSpecification {
        criteria = List.copyOf(criteria);
        assumptions = List.copyOf(assumptions);
        outOfScope = List.copyOf(outOfScope);
    }

    public record Criterion(String id, String text) {}
}
