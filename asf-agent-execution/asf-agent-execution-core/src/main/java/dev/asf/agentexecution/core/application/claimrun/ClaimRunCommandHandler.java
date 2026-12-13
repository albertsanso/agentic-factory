package dev.asf.agentexecution.core.application.claimrun;

import dev.asf.agentexecution.core.RunClaim;
import dev.asf.agentexecution.core.RunToken;
import dev.asf.agentexecution.core.SandboxCleaner;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.execution.api.SandboxId;
import java.time.Clock;
import java.time.Duration;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ClaimRunCommandHandler extends DomainCommandHandler<ClaimRunCommand> {

    private final RunRepository repository;
    private final SandboxCleaner sandboxes;
    private final Clock clock;
    private final Duration lease;
    private final int maxAttempts;

    public ClaimRunCommandHandler(RunRepository repository, SandboxCleaner sandboxes, Clock clock, Duration lease, int maxAttempts) {
        this.repository = repository;
        this.sandboxes = sandboxes;
        this.clock = clock;
        this.lease = lease;
        this.maxAttempts = maxAttempts;
    }

    @Override
    public DomainCommandResponse handle(ClaimRunCommand command) {
        var now = clock.instant();
        repository.updateExhausted(now, maxAttempts, run -> run.giveUp(now, maxAttempts));
        var token = RunToken.create();
        return repository
                .updateNextClaimable(
                        now,
                        maxAttempts,
                        run -> run.claim(now, now.plus(lease), maxAttempts, RunToken.hash(token)))
                .map(run -> DomainCommandResponse.successResponse(claim(run, token)))
                .orElseGet(() -> DomainCommandResponse.failResponse("No run is waiting"));
    }

    private RunClaim claim(Run run, String token) {
        if (run.attempt() > 1) {
            sandboxes.destroy(new SandboxId(run.id(), run.attempt() - 1));
        }
        return new RunClaim(
                run.id(), run.attempt(), token, run.task(), repository.outputs(run.task().workItemId()), lease);
    }
}
