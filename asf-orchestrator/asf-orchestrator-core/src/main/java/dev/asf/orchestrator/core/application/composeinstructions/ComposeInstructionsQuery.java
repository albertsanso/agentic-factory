package dev.asf.orchestrator.core.application.composeinstructions;

import dev.asf.orchestrator.core.domain.model.Clarification;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with the instructions of a run: the description of the work item, followed by the clarifications,
 * oldest first.
 */
public class ComposeInstructionsQuery extends DomainQuery {

    private final String description;
    private final List<Clarification> clarifications;

    public ComposeInstructionsQuery(String description, List<Clarification> clarifications) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.description = description;
        this.clarifications = List.copyOf(clarifications);
    }

    public String description() {
        return description;
    }

    public List<Clarification> clarifications() {
        return clarifications;
    }
}
