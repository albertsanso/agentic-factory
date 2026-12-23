package dev.asf.projectworkflow.core.application.findcurrentworkflow;

import dev.asf.projectworkflow.core.domain.model.WorkKind;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with the {@code WorkflowDefinition} that new work of this kind starts with, or fails if there is no
 * workflow for it.
 */
public class FindCurrentWorkflowQuery extends DomainQuery {

    private final WorkKind kind;

    public FindCurrentWorkflowQuery(WorkKind kind) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.kind = kind;
    }

    public WorkKind kind() {
        return kind;
    }
}
