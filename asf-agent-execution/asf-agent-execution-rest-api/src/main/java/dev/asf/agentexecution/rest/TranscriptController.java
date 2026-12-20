package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.core.Transcript;
import dev.asf.agentexecution.core.application.findtranscript.FindTranscriptQuery;
import dev.asf.agentexecution.core.application.recordtranscriptread.RecordTranscriptReadCommand;
import dev.asf.platform.kernel.RunId;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** What an agent and the model said in each attempt of a run. Only operators and auditors may call it. */
@RestController
public class TranscriptController {

    private final QueryBus queries;
    private final CommandBus commands;
    private final JsonMapper json = JsonMapper.builder().build();

    public TranscriptController(QueryBus queries, CommandBus commands) {
        this.queries = queries;
        this.commands = commands;
    }

    @GetMapping("/runs/{runId}/transcript")
    public ResponseEntity<TranscriptResponse> transcript(@PathVariable UUID runId, Principal caller) {
        DomainQueryResponse<Transcript> response = queries.push(new FindTranscriptQuery(new RunId(runId)));
        if (!response.isSuccess()) {
            return ResponseEntity.notFound().build();
        }
        // The content leaves only after the read is recorded: if the journal refuses, the request fails.
        var recorded = commands.push(new RecordTranscriptReadCommand(new RunId(runId), caller.getName()));
        if (!recorded.isSuccess()) {
            return ResponseEntity.notFound().build();
        }
        var transcript = response.getResponse();
        return ResponseEntity.ok(new TranscriptResponse(
                runId,
                transcript.attempts().stream()
                        .map(attempt -> new Attempt(
                                attempt.attempt(),
                                attempt.entries().stream().map(this::entry).toList()))
                        .toList()));
    }

    private Entry entry(Transcript.Entry entry) {
        return new Entry(
                entry.callId(),
                entry.answeredAt(),
                entry.firstTurn(),
                entry.omitted(),
                entry.sha256(),
                entry.content() == null ? null : json.readTree(entry.content()));
    }

    public record TranscriptResponse(UUID runId, List<Attempt> attempts) {}

    public record Attempt(int attempt, List<Entry> entries) {}

    public record Entry(
            UUID callId, Instant answeredAt, int firstTurn, String omitted, String sha256, JsonNode content) {}
}
