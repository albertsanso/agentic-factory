package dev.asf.projectworkflow.core.domain.model;

import dev.asf.platform.kernel.RiskTier;
import java.util.Map;

/**
 * What people decide after a stage: {@code approvers} holds each approver role with the lowest tier from which
 * it is required, and requested changes return to {@code returnTo}. With {@code signature}, an approval of the gate
 * counts only as a signature.
 */
public record Gate(String returnTo, Map<String, RiskTier> approvers, boolean signature) {

    /** The built-in approver: the person who asked for the work. They decide about its specification only. */
    public static final String REQUESTER = "requester";

    public Gate {
        approvers = Map.copyOf(approvers);
    }

    public Gate(String returnTo, Map<String, RiskTier> approvers) {
        this(returnTo, approvers, false);
    }

    public boolean asksRequester() {
        return approvers.containsKey(REQUESTER);
    }
}
