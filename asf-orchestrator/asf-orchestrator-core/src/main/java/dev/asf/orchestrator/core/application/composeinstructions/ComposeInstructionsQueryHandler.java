package dev.asf.orchestrator.core.application.composeinstructions;

import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class ComposeInstructionsQueryHandler extends DomainQueryHandler<ComposeInstructionsQuery, String> {

    @Override
    public DomainQueryResponse<String> handle(ComposeInstructionsQuery query) {
        var instructions = new StringBuilder(query.description());
        if (!query.clarifications().isEmpty()) {
            instructions.append("\n\nThis work was blocked before, and a person answered. Oldest first:");
        }
        for (var clarification : query.clarifications()) {
            instructions
                    .append("\n\nReason an agent's run gave for blocking (not the person's words):\n")
                    .append(clarification.reason())
                    .append("\n\nAnswer of the person:\n")
                    .append(clarification.answer());
        }
        return DomainQueryResponse.sucessResponse(instructions.toString());
    }
}
