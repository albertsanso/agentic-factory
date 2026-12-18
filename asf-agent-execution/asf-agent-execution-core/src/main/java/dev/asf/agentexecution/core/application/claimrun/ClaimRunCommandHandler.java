package dev.asf.agentexecution.core.application.claimrun;

import dev.asf.agentexecution.core.ReportShape;
import dev.asf.agentexecution.core.RunClaim;
import dev.asf.agentexecution.core.RunToken;
import dev.asf.agentexecution.core.SandboxCleaner;
import dev.asf.agentexecution.core.StageReports;
import dev.asf.agentexecution.core.domain.model.AttemptOutcome;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.agentexecution.core.domain.port.RunTimeline;
import dev.asf.agentexecution.core.domain.port.ToolCallRepository;
import dev.asf.execution.api.SandboxId;
import dev.asf.knowledge.api.ArtifactTypes;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ClaimRunCommandHandler extends DomainCommandHandler<ClaimRunCommand> {

    private final RunRepository repository;
    private final SandboxCleaner sandboxes;
    private final Clock clock;
    private final Duration lease;
    private final int maxAttempts;

    private final AgentVersionRepository agents;
    private final ToolCallRepository toolCalls;
    private final RunTimeline timeline;
    private final StageReports reports;
    private final ArtifactTypes artifactTypes;

    public ClaimRunCommandHandler(
            RunRepository repository,
            AgentVersionRepository agents,
            ToolCallRepository toolCalls,
            SandboxCleaner sandboxes,
            StageReports reports,
            ArtifactTypes artifactTypes,
            Clock clock,
            Duration lease,
            int maxAttempts) {
        this(repository, agents, toolCalls, sandboxes, reports, artifactTypes, clock, lease, maxAttempts,
                RunTimeline.NONE);
    }

    public ClaimRunCommandHandler(
            RunRepository repository,
            AgentVersionRepository agents,
            ToolCallRepository toolCalls,
            SandboxCleaner sandboxes,
            StageReports reports,
            ArtifactTypes artifactTypes,
            Clock clock,
            Duration lease,
            int maxAttempts,
            RunTimeline timeline) {
        this.reports = reports;
        this.artifactTypes = artifactTypes;
        this.agents = agents;
        this.toolCalls = toolCalls;
        this.timeline = timeline;
        this.repository = repository;
        this.sandboxes = sandboxes;
        this.clock = clock;
        this.lease = lease;
        this.maxAttempts = maxAttempts;
    }

    @Override
    public DomainCommandResponse handle(ClaimRunCommand command) {
        var now = clock.instant();
        var givenUp = new ArrayList<Lost>();
        repository.updateExhausted(now, maxAttempts, run -> {
            givenUp.add(Lost.of(run));
            run.giveUp(now, maxAttempts);
        });
        givenUp.forEach(lost -> {
            report(lost);
            timeline.runEnded(lost.run(), now);
        });
        var token = RunToken.create();
        var replaced = new ArrayList<Lost>();
        var claimed = repository.updateNextClaimable(now, maxAttempts, run -> {
            if (run.attempt() > 0) {
                replaced.add(Lost.of(run));
            }
            run.claim(now, now.plus(lease), maxAttempts, RunToken.hash(token));
        });
        replaced.forEach(this::report);
        return claimed.map(run -> DomainCommandResponse.successResponse(
                        timeline.inAttempt(run, RunTimeline.Step.CLAIM, () -> claim(run, token))))
                .orElseGet(() -> DomainCommandResponse.failResponse("No run is waiting"));
    }

    /** The attempt is over, whether its run failed or another attempt follows. */
    private void report(Lost lost) {
        toolCalls.deleteResults(lost.run().id(), lost.attempt());
        timeline.attemptEnded(lost.run(), lost.attempt(), lost.claimedAt(), lost.leaseUntil(), AttemptOutcome.LEASE_LOST);
    }

    private RunClaim claim(Run run, String token) {
        if (run.attempt() > 1) {
            sandboxes.destroy(new SandboxId(run.id(), run.attempt() - 1));
        }
        var agent = agents.find(run.task().agentRole(), run.agentVersion())
                .orElseThrow(() -> new IllegalStateException("No published version %s of the agent role '%s'"
                        .formatted(run.agentVersion(), run.task().agentRole())));
        var produces = agent.produces();
        var type = artifactTypes.find(produces.type(), produces.version())
                .orElseThrow(() -> new IllegalStateException(
                        "The agent %s produces %s, which is not a published artifact type".formatted(agent, produces)));
        return new RunClaim(
                run.id(),
                run.attempt(),
                token,
                run.task(),
                agent.prompt(),
                reports.history(run.task().workItemId()),
                lease,
                new ReportShape(type.type(), type.version(), type.schema()));
    }

    /** An attempt whose lease ran out, as it was before the run changed. */
    private record Lost(Run run, int attempt, Instant claimedAt, Instant leaseUntil) {

        static Lost of(Run run) {
            return new Lost(run, run.attempt(), run.claimedAt(), run.leaseUntil());
        }
    }
}
