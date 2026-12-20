package dev.asf.agentexecution.core.application.removesandboxes;

import dev.asf.agentexecution.core.FakeRemovals;
import dev.asf.agentexecution.core.SandboxCleaner;
import dev.asf.agentexecution.core.domain.model.PendingRemoval;
import dev.asf.execution.api.SandboxId;
import dev.asf.platform.kernel.RunId;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RemoveSandboxesCommandHandlerTest {

    private final RunId run = new RunId(new UUID(0, 1));
    private final FakeRemovals removals = new FakeRemovals();
    private final FakeRemovals.Sandboxes sandboxes = new FakeRemovals.Sandboxes();
    private final RemoveSandboxesCommandHandler handler =
            new RemoveSandboxesCommandHandler(removals, new SandboxCleaner(sandboxes, removals));

    @Test
    void removesEveryDueSandbox() {
        removals.due.addAll(List.of(new PendingRemoval(run, 1), new PendingRemoval(run, 2), new PendingRemoval(run, 3)));

        var response = handler.handle(new RemoveSandboxesCommand());

        assertTrue(response.isSuccess());
        assertEquals(
                List.of(new SandboxId(run, 1), new SandboxId(run, 2), new SandboxId(run, 3)), sandboxes.destroyed);
        assertEquals(3, removals.noted.size());
    }

    @Test
    void stopsAtTheFirstFailureAndTakesTheOthersAtTheNextCommand() {
        removals.due.addAll(List.of(new PendingRemoval(run, 1), new PendingRemoval(run, 2), new PendingRemoval(run, 3)));
        sandboxes.failing = Set.of(new SandboxId(run, 2));

        assertTrue(handler.handle(new RemoveSandboxesCommand()).isSuccess());

        assertEquals(List.of(new SandboxId(run, 1)), sandboxes.destroyed);
        assertEquals(1, removals.due.size());

        sandboxes.failing = Set.of();
        handler.handle(new RemoveSandboxesCommand());

        assertEquals(List.of(new SandboxId(run, 1), new SandboxId(run, 3)), sandboxes.destroyed);
        assertTrue(removals.due.isEmpty());
    }
}
