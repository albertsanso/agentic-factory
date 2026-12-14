package dev.asf.orchestrator.core.application.chooseaction;

import dev.asf.orchestrator.core.domain.model.Action;
import dev.asf.orchestrator.core.domain.model.Trigger;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@link Action} that follows in this workflow from what happened. */
public class ChooseActionQuery extends DomainQuery {

    private final CompiledWorkflow workflow;
    private final Trigger trigger;

    public ChooseActionQuery(CompiledWorkflow workflow, Trigger trigger) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workflow = workflow;
        this.trigger = trigger;
    }

    public CompiledWorkflow workflow() {
        return workflow;
    }

    public Trigger trigger() {
        return trigger;
    }
}
