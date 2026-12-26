package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.core.ReplayRejection;
import dev.asf.agentexecution.core.RunFilter;
import dev.asf.agentexecution.core.application.requestreplay.RequestReplayCommand;
import dev.asf.agentexecution.core.application.stopreplay.StopReplayCommand;
import dev.asf.agentexecution.core.RunPage;
import dev.asf.agentexecution.core.RunTrace;
import dev.asf.agentexecution.core.StepContent;
import dev.asf.agentexecution.core.Transcript;
import dev.asf.agentexecution.core.application.findtranscriptattempt.FindTranscriptAttemptQuery;
import dev.asf.agentexecution.core.application.findruns.FindRunsQuery;
import dev.asf.agentexecution.core.application.findrunstep.FindRunStepQuery;
import dev.asf.agentexecution.core.application.findruntrace.FindRunTraceQuery;
import dev.asf.agentexecution.core.application.recordtranscriptread.RecordTranscriptReadCommand;
import dev.asf.agentexecution.core.domain.model.RunPurpose;
import dev.asf.agentexecution.core.domain.model.RunStatus;
import dev.asf.platform.kernel.RunId;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.security.Principal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs over all work and what happened in each. Only operators and auditors may call it, who see every project. The
 * list and the steps of a run hold no content; the content of one step is a read of the transcript and recorded.
 */
@RestController
public class RunTraceController {

    private final QueryBus queries;
    private final CommandBus commands;
    private final TraceExport export;

    public RunTraceController(QueryBus queries, CommandBus commands, JsonMapper json) {
        this.queries = queries;
        this.commands = commands;
        this.export = new TraceExport(json);
    }

    @GetMapping("/runs")
    public ResponseEntity<RunPage> runs(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) RunStatus status,
            @RequestParam(required = false) String repository,
            @RequestParam(required = false) RunPurpose purpose,
            @RequestParam(required = false) String before) {
        DomainQueryResponse<RunPage> response = queries.push(
                new FindRunsQuery(new RunFilter(role, status, repository, purpose), before));
        return response.isSuccess()
                ? ResponseEntity.ok(response.getResponse())
                : ResponseEntity.badRequest().build();
    }

    @GetMapping("/runs/{id}/trace")
    public ResponseEntity<RunTrace> trace(@PathVariable UUID id) {
        DomainQueryResponse<RunTrace> response = queries.push(new FindRunTraceQuery(new RunId(id)));
        return response.isSuccess()
                ? ResponseEntity.ok(response.getResponse())
                : ResponseEntity.notFound().build();
    }

    /** A replay calls the model again and costs money, up to the budget of the run that it repeats. */
    @PostMapping("/runs/{id}/replays")
    public ResponseEntity<?> replay(@PathVariable UUID id, Principal caller) {
        var replay = UUID.randomUUID();
        var response = commands.push(new RequestReplayCommand(new RunId(id), new RunId(replay), caller.getName()));
        return response.isSuccess()
                ? ResponseEntity.status(HttpStatus.CREATED).body(new Replayed(replay))
                : refused((ReplayRejection) response.getResponse());
    }

    @PostMapping("/runs/{id}/stop")
    public ResponseEntity<?> stop(@PathVariable UUID id, Principal caller) {
        var response = commands.push(new StopReplayCommand(new RunId(id), caller.getName()));
        return response.isSuccess()
                ? ResponseEntity.noContent().build()
                : refused((ReplayRejection) response.getResponse());
    }

    private static ResponseEntity<?> refused(ReplayRejection rejection) {
        var problem = switch (rejection) {
            case ReplayRejection.NotFound() -> ProblemDetail.forStatus(HttpStatus.NOT_FOUND);
            case ReplayRejection.Refused(var reason) -> ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, reason);
        };
        return ResponseEntity.of(problem).build();
    }

    public record Replayed(UUID runId) {}

    /** The whole trace with the recorded content of its model calls, which is one read of the transcript. */
    @GetMapping("/runs/{id}/trace/export")
    public void export(@PathVariable UUID id, Principal caller, HttpServletResponse response) throws IOException {
        DomainQueryResponse<RunTrace> found = queries.push(new FindRunTraceQuery(new RunId(id)));
        if (!found.isSuccess()) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        // Recorded before the first byte leaves: if the journal refuses, the request fails.
        if (!commands.push(new RecordTranscriptReadCommand(new RunId(id), caller.getName())).isSuccess()) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"run-" + id + "-trace.json\"");
        export.write(
                found.getResponse(),
                attempt -> {
                    DomainQueryResponse<List<Transcript.Entry>> entries =
                            queries.push(new FindTranscriptAttemptQuery(new RunId(id), attempt));
                    return entries.getResponse();
                },
                response.getOutputStream());
    }

    @GetMapping("/runs/{id}/steps/{kind}/{stepId}")
    public ResponseEntity<StepContent> step(
            @PathVariable UUID id, @PathVariable String kind, @PathVariable String stepId, Principal caller) {
        RunTrace.Kind wanted;
        try {
            wanted = RunTrace.Kind.valueOf(kind.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
        DomainQueryResponse<StepContent> response =
                queries.push(new FindRunStepQuery(new RunId(id), wanted, stepId));
        if (!response.isSuccess()) {
            return ResponseEntity.notFound().build();
        }
        // The content leaves only after the read is recorded: if the journal refuses, the request fails.
        var recorded = commands.push(new RecordTranscriptReadCommand(new RunId(id), caller.getName()));
        return recorded.isSuccess()
                ? ResponseEntity.ok(response.getResponse())
                : ResponseEntity.notFound().build();
    }
}
