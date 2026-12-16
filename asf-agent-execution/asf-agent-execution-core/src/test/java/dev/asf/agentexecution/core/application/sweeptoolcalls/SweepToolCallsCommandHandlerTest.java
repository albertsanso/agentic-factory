package dev.asf.agentexecution.core.application.sweeptoolcalls;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.asf.agentexecution.core.FakeToolCalls;
import dev.asf.agentexecution.core.domain.model.ContentDigest;
import dev.asf.agentexecution.core.domain.model.ToolCall;
import dev.asf.agentexecution.core.domain.model.ToolCallOutcome;
import dev.asf.platform.kernel.RunId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SweepToolCallsCommandHandlerTest {

    private final FakeToolCalls calls = new FakeToolCalls();

    @Test
    void recordsAnUnfinishedCallAsUnknownOnce() {
        var call = ToolCall.allowed(
                UUID.randomUUID(),
                new RunId(UUID.randomUUID()),
                1,
                "a",
                "run_command",
                new ContentDigest(1, "aa"),
                Instant.EPOCH);
        calls.insert(call);
        var handler = new SweepToolCallsCommandHandler(calls);

        handler.handle(new SweepToolCallsCommand());
        handler.handle(new SweepToolCallsCommand());

        assertEquals(ToolCallOutcome.UNKNOWN, call.outcome());
        assertEquals(1, call.getEvents().size());
        assertEquals(List.of("ended", "ended"), calls.deleted);
    }
}
