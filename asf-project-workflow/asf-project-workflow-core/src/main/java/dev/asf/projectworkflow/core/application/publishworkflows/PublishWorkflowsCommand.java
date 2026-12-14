package dev.asf.projectworkflow.core.application.publishworkflows;

import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Stores the versions that are new. Fails with a reason if a stored one has other content. */
public class PublishWorkflowsCommand extends DomainCommand {

    private final List<WorkflowDefinition> definitions;

    public PublishWorkflowsCommand(List<WorkflowDefinition> definitions) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.definitions = List.copyOf(definitions);
    }

    public List<WorkflowDefinition> definitions() {
        return definitions;
    }
}
