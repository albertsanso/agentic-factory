package dev.asf.projectworkflow.core.application.publishworkflows;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Stores the versions that are new. Fails with a reason if a stored one has other content. */
public class PublishWorkflowsCommand extends DomainCommand {

    private final List<WorkflowDefinition> definitions;

    private final Map<WorkflowRef, String> files;

    /** {@code files} names the file of each version, for the message about one that is refused. */
    public PublishWorkflowsCommand(List<WorkflowDefinition> definitions, Map<WorkflowRef, String> files) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.definitions = List.copyOf(definitions);
        this.files = Map.copyOf(files);
    }

    public PublishWorkflowsCommand(List<WorkflowDefinition> definitions) {
        this(definitions, Map.of());
    }

    public String file(WorkflowRef ref) {
        return files.getOrDefault(ref, ref.toString());
    }

    public List<WorkflowDefinition> definitions() {
        return definitions;
    }
}
