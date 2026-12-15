package dev.asf.orchestrator.core.application.composeinstructions;

import dev.asf.orchestrator.core.domain.model.Clarification;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class ComposeInstructionsQueryHandler extends DomainQueryHandler<ComposeInstructionsQuery, String> {

    @Override
    public DomainQueryResponse<String> handle(ComposeInstructionsQuery query) {
        var instructions = new StringBuilder(query.description());
        if (!query.clarifications().isEmpty()) {
            instructions.append(
                    query.clarifications().stream().anyMatch(Clarification::requestedChange)
                            ? "\n\nPeople have said the following about this work. Oldest first:"
                            : "\n\nThis work was blocked before, and a person answered. Oldest first:");
        }
        for (var clarification : query.clarifications()) {
            if (clarification.requestedChange()) {
                instructions
                        .append("\n\nA reviewer looked at the result of this work and asked for this change:\n")
                        .append(clarification.answer());
            } else {
                instructions
                        .append("\n\nReason an agent's run gave for blocking (not the person's words):\n")
                        .append(clarification.reason())
                        .append("\n\nAnswer of the person:\n")
                        .append(clarification.answer());
            }
        }
        return DomainQueryResponse.sucessResponse(instructions.toString());
    }
}
