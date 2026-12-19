package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.api.ModelCallUsage;
import dev.asf.agentexecution.api.UsageLedger;
import dev.asf.agentexecution.core.application.recordmodelcall.RecordModelCallCommand;
import dev.asf.agentexecution.core.domain.model.ModelUsage;
import dev.asf.agentexecution.core.domain.model.Redaction;
import dev.asf.platform.kernel.RunId;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Serves {@link UsageLedger} to the LLM gateway. The IDs in the path count, not those in the body. */
@RestController
public class ModelCallController {

    private final CommandBus commands;

    public ModelCallController(CommandBus commands) {
        this.commands = commands;
    }

    @PutMapping("/runs/{id}/model-calls/{callId}")
    public ResponseEntity<Void> record(
            @PathVariable UUID id, @PathVariable UUID callId, @RequestBody ModelCallUsage call) {
        var usages = call.usages().stream()
                .map(usage -> new ModelUsage(
                        usage.model(),
                        usage.inputTokens(),
                        usage.cacheWrite5mTokens(),
                        usage.cacheWrite1hTokens(),
                        usage.cacheReadTokens(),
                        usage.outputTokens(),
                        usage.costUsd()))
                .toList();
        var redactions = call.redactions().stream()
                .map(redaction -> new Redaction(redaction.place(), redaction.kind()))
                .toList();
        var content = call.content() == null
                ? null
                : new RecordModelCallCommand.Content(
                        call.content().attempt(),
                        call.content().firstTurn(),
                        call.content().omitted(),
                        call.content().body());
        var known = commands.push(new RecordModelCallCommand(
                                callId, new RunId(id), call.answeredAt(), usages, redactions, content))
                .isSuccess();
        return ResponseEntity.status(known ? HttpStatus.NO_CONTENT : HttpStatus.NOT_FOUND).build();
    }
}
