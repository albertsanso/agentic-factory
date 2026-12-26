package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.core.RunTrace;
import dev.asf.agentexecution.core.Transcript;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.function.IntFunction;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes the export of a trace, whose format {@code docs/run-trace-1.schema.json} describes. The content of each entry is
 * a string that holds the recorded bytes, so that its hash can be checked; rendered as an object it would not match.
 * One attempt at a time is read and written, so that memory holds one.
 */
class TraceExport {

    static final String FORMAT = "asf-run-trace/1";

    private final JsonMapper json;

    TraceExport(JsonMapper json) {
        this.json = json;
    }

    void write(RunTrace trace, IntFunction<List<Transcript.Entry>> entries, OutputStream out) throws IOException {
        try (var generator = json.createGenerator(out)) {
            generator.writeStartObject();
            generator.writeStringProperty("format", FORMAT);
            generator.writeName("trace");
            generator.writePOJO(trace);
            generator.writeName("transcript");
            generator.writeStartArray();
            for (var attempt : trace.attempts()) {
                write(generator, attempt.attempt(), entries.apply(attempt.attempt()));
                generator.flush();
            }
            generator.writeEndArray();
            generator.writeEndObject();
        }
    }

    private static void write(JsonGenerator generator, int attempt, List<Transcript.Entry> entries) {
        generator.writeStartObject();
        generator.writeNumberProperty("attempt", attempt);
        generator.writeName("entries");
        generator.writeStartArray();
        for (var entry : entries) {
            generator.writeStartObject();
            generator.writeStringProperty("callId", entry.callId().toString());
            generator.writeStringProperty("answeredAt", entry.answeredAt().toString());
            generator.writeNumberProperty("firstTurn", entry.firstTurn());
            generator.writeStringProperty("omitted", entry.omitted());
            generator.writeStringProperty("sha256", entry.sha256());
            generator.writeStringProperty("content", entry.content());
            generator.writeEndObject();
        }
        generator.writeEndArray();
        generator.writeEndObject();
    }
}
