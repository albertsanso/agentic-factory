package dev.asf.agentexecution.core.application.publishagentversions;

import dev.asf.agentexecution.core.DeclaredAgent;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Stores the versions that are new. Fails with a reason, having stored none, if a definition is invalid or a
 * stored version has other content.
 */
public class PublishAgentVersionsCommand extends DomainCommand {

    private final List<DeclaredAgent> definitions;

    public PublishAgentVersionsCommand(List<DeclaredAgent> definitions) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.definitions = List.copyOf(definitions);
    }

    public List<DeclaredAgent> definitions() {
        return definitions;
    }
}
