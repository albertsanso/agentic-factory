package dev.asf.agentexecution.core.application.recordegress;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.asf.agentexecution.core.FakeEgressRequests;
import dev.asf.agentexecution.core.domain.model.EgressRequest;
import dev.asf.platform.kernel.RunId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RecordEgressCommandHandlerTest {

    private static final RunId RUN = new RunId(new UUID(0, 1));
    private static final UUID CALL = new UUID(0, 9);

    private final FakeEgressRequests stored = new FakeEgressRequests();
    private final RecordEgressCommandHandler handler = new RecordEgressCommandHandler(stored);

    private static EgressRequest request(long sequence, UUID call, String host, String decision) {
        return new EgressRequest(RUN, 1, sequence, call, Instant.EPOCH, host, 443, decision, "x");
    }

    @Test
    void storesRequestsWithAndWithoutAToolCall() {
        handler.handle(new RecordEgressCommand(
                List.of(request(1, CALL, "registry.test", "ALLOWED"), request(2, null, "other.test", "REFUSED"))));

        assertEquals(2, stored.stored.size());
        assertEquals(CALL, stored.stored.get(0).toolCallId());
        assertNull(stored.stored.get(1).toolCallId());
    }

    @Test
    void ignoresARepeatedRunAttemptAndSequence() {
        var command = new RecordEgressCommand(List.of(request(1, CALL, "registry.test", "ALLOWED")));

        assertEquals(true, handler.handle(command).isSuccess());
        assertEquals(true, handler.handle(command).isSuccess());
        handler.handle(new RecordEgressCommand(List.of(request(1, null, "registry.test", "ALLOWED"))));

        assertEquals(1, stored.stored.size());
    }

    @Test
    void anEmptyListStoresNothing() {
        handler.handle(new RecordEgressCommand(List.of()));

        assertEquals(0, stored.stored.size());
    }
}
