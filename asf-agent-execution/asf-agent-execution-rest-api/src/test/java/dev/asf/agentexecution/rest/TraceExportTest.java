package dev.asf.agentexecution.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.RunTrace;
import dev.asf.agentexecution.core.Transcript;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class TraceExportTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    private static RunTrace.Attempt attempt(int number) {
        return new RunTrace.Attempt(number, NOW, true, NOW, "SUCCEEDED", List.of());
    }

    @Test
    void readsTheNextAttemptOnlyAfterTheOneBeforeWasWritten() throws IOException {
        var trace = new RunTrace(
                UUID.randomUUID(), "WORK", "SUCCEEDED", "coder", "1.0.0", "implement", null, "demo",
                UUID.randomUUID(), null, NOW, NOW, null, null, false,
                new RunTrace.Totals(1L, 0, 0, 0, 0, null, BigDecimal.ZERO, true, 0, 0, 0),
                List.of(attempt(1), attempt(2)), List.of(), null, List.of(), null);
        var out = new ByteArrayOutputStream();
        var writtenBefore = new ArrayList<String>();

        new TraceExport(JsonMapper.builder().build())
                .write(
                        trace,
                        number -> {
                            writtenBefore.add(out.toString(StandardCharsets.UTF_8));
                            return List.of(new Transcript.Entry(
                                    UUID.randomUUID(), NOW, 0, null, "hash", "content-of-" + number));
                        },
                        out);

        assertEquals(2, writtenBefore.size());
        assertTrue(writtenBefore.get(1).contains("content-of-1"));
        assertTrue(out.toString(StandardCharsets.UTF_8).contains("content-of-2"));
    }
}
