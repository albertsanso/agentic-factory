package dev.asf.projectworkflow.core.application.findworkflowtemplates;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code WorkflowTemplates} for a risk class, or for none if it is null, or fails if the active policy does
 * not define the class. */
public class FindWorkflowTemplatesQuery extends DomainQuery {

    private final String riskClass;

    public FindWorkflowTemplatesQuery(String riskClass) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.riskClass = riskClass;
    }

    public String riskClass() {
        return riskClass;
    }
}
