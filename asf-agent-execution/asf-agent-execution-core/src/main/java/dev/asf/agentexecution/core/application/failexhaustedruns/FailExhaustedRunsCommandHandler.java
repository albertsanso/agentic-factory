package dev.asf.agentexecution.core.application.failexhaustedruns;

import dev.asf.agentexecution.core.SandboxCleaner;
import dev.asf.agentexecution.core.domain.model.AttemptOutcome;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.agentexecution.core.domain.port.RunTimeline;
import dev.asf.agentexecution.core.domain.port.ToolCallRepository;
import dev.asf.execution.api.SandboxId;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class FailExhaustedRunsCommandHandler extends DomainCommandHandler<FailExhaustedRunsCommand> {

    private final RunRepository repository;
    private final ToolCallRepository toolCalls;
    private final SandboxCleaner sandboxes;
    private final RunTimeline timeline;
    private final Clock clock;
    private final int maxAttempts;

    public FailExhaustedRunsCommandHandler(
            RunRepository repository,
            ToolCallRepository toolCalls,
            SandboxCleaner sandboxes,
            RunTimeline timeline,
            Clock clock,
            int maxAttempts) {
        this.repository = repository;
        this.toolCalls = toolCalls;
        this.sandboxes = sandboxes;
        this.timeline = timeline;
        this.clock = clock;
        this.maxAttempts = maxAttempts;
    }

    @Override
    public DomainCommandResponse handle(FailExhaustedRunsCommand command) {
        var now = clock.instant();
        var failed = new ArrayList<Lost>();
        repository.updateExhausted(now, maxAttempts, run -> {
            failed.add(new Lost(run, run.attempt(), run.claimedAt(), run.leaseUntil()));
            run.giveUp(now, maxAttempts);
        });
        failed.forEach(lost -> {
            toolCalls.deleteResults(lost.run().id(), lost.attempt());
            timeline.attemptEnded(
                    lost.run(), lost.attempt(), lost.claimedAt(), lost.leaseUntil(), AttemptOutcome.LEASE_LOST);
            timeline.runEnded(lost.run(), now);
        });
        // After the transaction, whether or not a workspace was opened: removing a missing sandbox does nothing,
        // and a sandbox may exist before the flag does. A failure leaves the sandbox to expire.
        failed.forEach(lost -> sandboxes.destroy(new SandboxId(lost.run().id(), lost.attempt())));
        return DomainCommandResponse.successResponse(failed.size());
    }

    /** The last attempt, as it was before the run failed. */
    private record Lost(Run run, int attempt, Instant claimedAt, Instant leaseUntil) {}
}
