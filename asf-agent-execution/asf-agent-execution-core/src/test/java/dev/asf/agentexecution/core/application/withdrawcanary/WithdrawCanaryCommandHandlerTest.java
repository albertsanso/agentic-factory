package dev.asf.agentexecution.core.application.withdrawcanary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.CanaryRejection;
import dev.asf.agentexecution.core.InMemoryCanaries;
import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.CanaryRules;
import dev.asf.agentexecution.core.domain.model.CanaryStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.junit.jupiter.api.Test;

class WithdrawCanaryCommandHandlerTest {

    private final InMemoryCanaries canaries = new InMemoryCanaries();
    private final AgentCanary canary = AgentCanary.start(
            "coder", new AgentVersionNumber(1, 1, 0), List.of("demo"), new CanaryRules(10, 40, 30), BigDecimal.ONE,
            "ann", "why", false, Instant.EPOCH);

    @Test
    void endsARunningCanaryOnceWithAReason() {
        canaries.add(canary);

        assertInstanceOf(CanaryRejection.Invalid.class, withdraw("coder", canary.id(), "  ").getResponse());
        assertEquals(CanaryStatus.RUNNING, canary.status());

        assertTrue(withdraw("coder", canary.id(), " Too slow ").isSuccess());
        assertEquals(CanaryStatus.WITHDRAWN, canary.status());
        assertEquals("Too slow", canary.endReason());
        assertEquals("bob", canary.endedBy());

        assertInstanceOf(CanaryRejection.Refused.class, withdraw("coder", canary.id(), "again").getResponse());
    }

    @Test
    void knowsNoCanaryOfAnotherRole() {
        canaries.add(canary);

        assertEquals(new CanaryRejection.NotFound(), withdraw("tester", canary.id(), "why").getResponse());
        assertEquals(new CanaryRejection.NotFound(), withdraw("coder", UUID.randomUUID(), "why").getResponse());
    }

    private DomainCommandResponse withdraw(String role, UUID id, String reason) {
        return new WithdrawCanaryCommandHandler(canaries, Clock.systemUTC())
                .handle(new WithdrawCanaryCommand(role, id, "bob", reason));
    }
}
