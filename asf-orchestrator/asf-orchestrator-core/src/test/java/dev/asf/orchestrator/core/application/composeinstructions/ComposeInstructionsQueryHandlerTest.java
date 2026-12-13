package dev.asf.orchestrator.core.application.composeinstructions;

import dev.asf.orchestrator.core.domain.model.Clarification;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ComposeInstructionsQueryHandlerTest {

    private final ComposeInstructionsQueryHandler handler = new ComposeInstructionsQueryHandler();

    @Test
    void leavesInstructionsWithoutClarificationsUnchanged() {
        assertEquals("Add an endpoint", compose("Add an endpoint", List.of()));
    }

    @Test
    void appendsTheClarificationsOldestFirst() {
        var instructions = compose(
                "Add an endpoint",
                List.of(new Clarification("Which service?", "Payments"), new Clarification("Which path?", "/health")));

        assertTrue(instructions.startsWith("Add an endpoint\n\n"));
        assertTrue(instructions.indexOf("Which service?") < instructions.indexOf("Payments"));
        assertTrue(instructions.indexOf("Payments") < instructions.indexOf("Which path?"));
        assertTrue(instructions.endsWith("/health"));
    }

    private String compose(String description, List<Clarification> clarifications) {
        return (String) handler.handle(new ComposeInstructionsQuery(description, clarifications)).getResponse();
    }
}
