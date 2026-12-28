package dev.asf.projectworkflow.core.application.publishworkflows;

import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowVersionNumber;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import java.util.ArrayList;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class PublishWorkflowsCommandHandler extends DomainCommandHandler<PublishWorkflowsCommand> {

    private final WorkflowDefinitionRepository repository;

    public PublishWorkflowsCommandHandler(WorkflowDefinitionRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(PublishWorkflowsCommand command) {
        var unpublished = new ArrayList<WorkflowDefinition>();
        for (var definition : command.definitions()) {
            var published = repository.find(definition.ref());
            if (published.isEmpty() && WorkflowVersionNumber.isOfPortal(definition.ref().version())) {
                return DomainCommandResponse.failResponse(
                        ("%s defines %s, whose last number is in the range of versions from the portal: it must be "
                                        + "below %d.")
                                .formatted(command.file(definition.ref()), definition.ref(),
                                        WorkflowVersionNumber.FIRST_OF_PORTAL));
            }
            if (published.isEmpty()) {
                unpublished.add(definition);
            } else if (!published.get().equals(definition)) {
                return DomainCommandResponse.failResponse(
                        "%s is published with other content. A change needs a new version."
                                .formatted(definition.ref()));
            }
        }
        repository.add(unpublished);
        return DomainCommandResponse.successResponse(unpublished.size());
    }
}
