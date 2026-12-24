package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.RiskTier;
import java.util.Collections;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * Where a work item stands with one stage of its workflow. {@code approvers} holds each approver role of the gate
 * after the stage with the lowest tier from which it must approve; it is empty without a gate.
 * {@code runsTasks} if the stage carries out the tasks of the plan that the stage before it writes.
 */
public record StagePosition(String stage, State state, SortedMap<String, RiskTier> approvers, boolean runsTasks) {

    public enum State {
        DONE,
        CURRENT,
        UPCOMING
    }

    public StagePosition {
        approvers = Collections.unmodifiableSortedMap(new TreeMap<>(approvers));
    }
}
