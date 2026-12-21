package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.api.ToolCallAnswer;
import dev.asf.agentexecution.api.ToolCallLedger;
import dev.asf.agentexecution.api.ToolCallReport;
import dev.asf.agentexecution.api.ToolCallRequest;
import dev.asf.agentexecution.core.ToolCallAdmission;
import dev.asf.agentexecution.core.application.admittoolcall.AdmitToolCallCommand;
import dev.asf.agentexecution.core.application.finishtoolcall.FinishToolCallCommand;
import dev.asf.agentexecution.core.application.recordegress.RecordEgressCommand;
import dev.asf.agentexecution.core.domain.model.ContentDigest;
import dev.asf.agentexecution.core.domain.model.EgressRequest;
import dev.asf.agentexecution.core.domain.model.ToolCallOutcome;
import dev.asf.platform.kernel.RunId;
import java.time.Duration;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Serves {@link ToolCallLedger} to the tool gateway. The IDs in the path count, not those in the body. */
@RestController
public class ToolCallController {

    private final CommandBus commands;

    public ToolCallController(CommandBus commands) {
        this.commands = commands;
    }

    @PostMapping("/runs/{id}/attempts/{attempt}/tool-calls")
    public ResponseEntity<ToolCallAnswer> admit(
            @PathVariable UUID id, @PathVariable int attempt, @RequestBody ToolCallRequest call) {
        if (call.tool() == null || call.argumentsSha256() == null) {
            return ResponseEntity.badRequest().build();
        }
        var response = commands.push(new AdmitToolCallCommand(
                new RunId(id),
                attempt,
                call.callId(),
                call.tool(),
                new ContentDigest(call.argumentsSize(), call.argumentsSha256()),
                call.denialReason(),
                call.limit()));
        if (!response.isSuccess()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(switch ((ToolCallAdmission) response.getResponse()) {
            case ToolCallAdmission.Admitted(var toolCallId) -> ToolCallAnswer.admitted(toolCallId);
            case ToolCallAdmission.Denied(var reason) -> ToolCallAnswer.denied(reason);
            case ToolCallAdmission.Replay(var result, var error) -> ToolCallAnswer.replay(result, error);
            case ToolCallAdmission.Unknown() -> ToolCallAnswer.unknown();
        });
    }

    @PutMapping("/runs/{id}/attempts/{attempt}/tool-calls/{toolCallId}/outcome")
    public ResponseEntity<Void> finish(
            @PathVariable UUID id,
            @PathVariable int attempt,
            @PathVariable UUID toolCallId,
            @RequestBody ToolCallReport report) {
        if (report.outcome() == null) {
            return ResponseEntity.badRequest().build();
        }
        var known = commands.push(new FinishToolCallCommand(
                        toolCallId,
                        new RunId(id),
                        ToolCallOutcome.valueOf(report.outcome().name()),
                        Duration.ofMillis(report.durationMillis()),
                        report.resultSize() == null
                                ? null
                                : new ContentDigest(report.resultSize(), report.resultSha256()),
                        report.result()))
                .isSuccess();
        if (known && !report.egress().isEmpty()) {
            // A repeat of the report stores nothing again: the requests are unique by run, attempt and sequence.
            commands.push(new RecordEgressCommand(report.egress().stream()
                    .map(r -> new EgressRequest(
                            new RunId(id), attempt, r.sequence(), toolCallId, r.time(), r.host(), r.port(),
                            r.decision(), r.reason()))
                    .toList()));
        }
        return ResponseEntity.status(known ? HttpStatus.NO_CONTENT : HttpStatus.NOT_FOUND).build();
    }
}
