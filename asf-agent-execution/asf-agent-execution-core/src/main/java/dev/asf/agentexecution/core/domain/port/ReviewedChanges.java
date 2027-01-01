package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ReviewCounts;
import dev.asf.agentexecution.core.domain.model.ReviewedChange;
import java.util.Map;

/** The reviews of changes that were merged without a person, by the version that wrote them. */
public interface ReviewedChanges {

    /** Stores it unless the work item has one. */
    void add(ReviewedChange change);

    /** Of each version of the role that has a reviewed change. */
    Map<AgentVersionNumber, ReviewCounts> of(String role);
}
