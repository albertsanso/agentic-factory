package dev.asf.governance.core;

import dev.asf.agentexecution.api.Specification;
import java.time.Instant;

/** A version of the specification of a work item; {@code approvedBy} and {@code approvedAt} are null if nobody did. */
public record SpecificationVersion(Specification specification, String approvedBy, Instant approvedAt) {

    public boolean approved() {
        return approvedBy != null;
    }
}
