package dev.asf.operations.core.domain.model;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * An action on production that waits for a person or was agreed to. Its inputs are those of the runbook, filled in
 * by the factory; {@code digest} names all of it in a decision. {@code run} is the run that the work item waits for.
 */
public record Proposal(
        UUID gateId,
        UUID run,
        String runbook,
        String version,
        String action,
        String title,
        String workflow,
        String ref,
        Map<String, String> inputs,
        String digest,
        boolean requested) {

    public Proposal {
        inputs = Collections.unmodifiableMap(new TreeMap<>(inputs));
    }

    Proposal asRequested() {
        return new Proposal(gateId, run, runbook, version, action, title, workflow, ref, inputs, digest, true);
    }

    /** What would be started, in words of the factory and of the people who wrote the runbook. */
    public String describe() {
        var given = inputs.entrySet().stream()
                .map(input -> input.getKey() + "=" + input.getValue())
                .collect(Collectors.joining(", "));
        return "Runbook %s@%s starts the workflow %s at %s%s"
                .formatted(runbook, version, workflow, ref, given.isEmpty() ? "" : " with " + given);
    }
}
