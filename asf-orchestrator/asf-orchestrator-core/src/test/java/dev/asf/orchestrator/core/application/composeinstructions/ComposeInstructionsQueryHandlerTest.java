package dev.asf.orchestrator.core.application.composeinstructions;

import dev.asf.orchestrator.core.domain.model.Clarification;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

    @Test
    void introducesARequestedChangeAsTheWordsOfAReviewerInOrder() {
        var instructions = compose(
                "Add an endpoint",
                List.of(
                        new Clarification("Which service?", "Payments"),
                        Clarification.requestedChange("Name it /health"),
                        new Clarification("Which port?", "8080")));

        var answer = "Answer of the person:\nPayments";
        var request = "asked for this change:\nName it /health";
        assertTrue(instructions.contains(answer));
        assertTrue(instructions.contains(request));
        assertTrue(instructions.indexOf(answer) < instructions.indexOf(request));
        assertTrue(instructions.indexOf(request) < instructions.indexOf("Which port?"));
        assertFalse(instructions.contains("blocked before"));
    }

    @Test
    void keepsTheInstructionsWithoutRequestsAsTheyWere() {
        assertEquals(
                "Add an endpoint\n\nThis work was blocked before, and a person answered. Oldest first:"
                        + "\n\nReason an agent's run gave for blocking (not the person's words):\nWhich service?"
                        + "\n\nAnswer of the person:\nPayments",
                compose("Add an endpoint", List.of(new Clarification("Which service?", "Payments"))));
    }

    private String compose(String description, List<Clarification> clarifications) {
        return (String) handler.handle(new ComposeInstructionsQuery(description, clarifications)).getResponse();
    }
}
