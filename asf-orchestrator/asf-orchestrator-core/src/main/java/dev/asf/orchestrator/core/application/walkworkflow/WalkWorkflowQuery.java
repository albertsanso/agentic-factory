package dev.asf.orchestrator.core.application.walkworkflow;

import dev.asf.orchestrator.core.domain.model.WalkDemands;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import java.time.ZonedDateTime;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@link dev.asf.orchestrator.core.domain.model.WalkReport} of every way through the workflow. */
public class WalkWorkflowQuery extends DomainQuery {

    private final CompiledWorkflow workflow;
    private final Set<String> keeping;
    private final WalkDemands demands;

    public WalkWorkflowQuery(CompiledWorkflow workflow, Set<String> keeping, WalkDemands demands) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workflow = workflow;
        this.keeping = Set.copyOf(keeping);
        this.demands = demands;
    }

    public CompiledWorkflow workflow() {
        return workflow;
    }

    public Set<String> keeping() {
        return keeping;
    }

    public WalkDemands demands() {
        return demands;
    }
}
