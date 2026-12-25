package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentexecution.api.RunQueue;
import dev.asf.agentexecution.api.RunResult;
import dev.asf.agentexecution.core.RunClaim;
import dev.asf.agentexecution.core.application.claimrun.ClaimRunCommand;
import dev.asf.agentexecution.core.application.finishrun.FinishRunCommand;
import dev.asf.agentexecution.core.application.renewlease.RenewLeaseCommand;
import dev.asf.agentexecution.core.domain.model.RunOutcome;
import dev.asf.platform.kernel.RunId;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Serves {@link RunQueue} to the agent workers. */
@RestController
@RequestMapping("/runs")
public class RunController {

    private final CommandBus commands;

    public RunController(CommandBus commands) {
        this.commands = commands;
    }

    @PostMapping("/claim")
    public ResponseEntity<ClaimedRun> claim() {
        var response = commands.push(new ClaimRunCommand());
        return response.isSuccess()
                ? ResponseEntity.ok(Contract.claimedRun((RunClaim) response.getResponse()))
                : ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/attempts/{attempt}/lease")
    public ResponseEntity<Void> renew(@PathVariable UUID id, @PathVariable int attempt) {
        var renewed = commands.push(new RenewLeaseCommand(new RunId(id), attempt)).isSuccess();
        return ResponseEntity.status(renewed ? HttpStatus.NO_CONTENT : HttpStatus.CONFLICT).build();
    }

    @PostMapping("/{id}/attempts/{attempt}/succeeded")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void succeeded(@PathVariable UUID id, @PathVariable int attempt, @RequestBody RunResult.Succeeded result) {
        finish(
                id,
                attempt,
                new RunOutcome.Succeeded(
                        result.summary(), result.output(), Contract.riskClaim(result.risk()), result.report()));
    }

    @PostMapping("/{id}/attempts/{attempt}/failed")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void failed(@PathVariable UUID id, @PathVariable int attempt, @RequestBody RunResult.Failed result) {
        finish(id, attempt, new RunOutcome.Failed(
                result.reason(),
                dev.asf.agentexecution.core.domain.model.FailureCause.valueOf(result.cause().name()),
                result.question()));
    }

    @PostMapping("/{id}/attempts/{attempt}/defects-found")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void defectsFound(
            @PathVariable UUID id, @PathVariable int attempt, @RequestBody RunResult.DefectsFound result) {
        finish(
                id,
                attempt,
                new RunOutcome.DefectsFound(
                        result.summary(), result.findings(), Contract.riskClaim(result.risk()), result.report()));
    }

    private void finish(UUID id, int attempt, RunOutcome outcome) {
        var response = commands.push(new FinishRunCommand(new RunId(id), attempt, outcome));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
    }
}
