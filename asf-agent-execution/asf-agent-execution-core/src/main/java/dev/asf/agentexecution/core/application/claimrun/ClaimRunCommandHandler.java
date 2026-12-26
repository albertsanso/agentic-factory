package dev.asf.agentexecution.core.application.claimrun;

import dev.asf.agentexecution.core.ReportShape;
import dev.asf.agentexecution.core.RunClaim;
import dev.asf.agentexecution.core.RunToken;
import dev.asf.agentexecution.core.StageReports;
import dev.asf.agentexecution.core.domain.model.AttemptOutcome;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.StageReport;
import dev.asf.agentexecution.core.domain.port.Replays;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.agentexecution.core.domain.port.RunTimeline;
import dev.asf.agentexecution.core.domain.port.ToolCallRepository;
import dev.asf.knowledge.api.ArtifactTypes;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ClaimRunCommandHandler extends DomainCommandHandler<ClaimRunCommand> {

    private final RunRepository repository;
    private final Clock clock;
    private final Duration lease;
    private final int maxAttempts;

    private final AgentVersionRepository agents;
    private final ToolCallRepository toolCalls;
    private final RunTimeline timeline;
    private final StageReports reports;
    private final ArtifactTypes artifactTypes;
    private final Replays replays;

    public ClaimRunCommandHandler(
            RunRepository repository,
            AgentVersionRepository agents,
            ToolCallRepository toolCalls,
            StageReports reports,
            ArtifactTypes artifactTypes,
            Clock clock,
            Duration lease,
            int maxAttempts) {
        this(repository, agents, toolCalls, reports, artifactTypes, clock, lease, maxAttempts,
                RunTimeline.NONE, Replays.NONE);
    }

    public ClaimRunCommandHandler(
            RunRepository repository,
            AgentVersionRepository agents,
            ToolCallRepository toolCalls,
            StageReports reports,
            ArtifactTypes artifactTypes,
            Clock clock,
            Duration lease,
            int maxAttempts,
            RunTimeline timeline,
            Replays replays) {
        this.replays = replays;
        this.reports = reports;
        this.artifactTypes = artifactTypes;
        this.agents = agents;
        this.toolCalls = toolCalls;
        this.timeline = timeline;
        this.repository = repository;
        this.clock = clock;
        this.lease = lease;
        this.maxAttempts = maxAttempts;
    }

    @Override
    public DomainCommandResponse handle(ClaimRunCommand command) {
        var now = clock.instant();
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

    /**
     * The attempt is over and another one follows. Its sandbox is left to the sweep of pending removals: removing it
     * here would spend the lease of the new attempt before its worker holds the claim.
     */
    private void report(Lost lost) {
        toolCalls.deleteResults(lost.run().id(), lost.attempt());
        timeline.attemptEnded(lost.run(), lost.attempt(), lost.claimedAt(), lost.leaseUntil(), AttemptOutcome.LEASE_LOST);
    }

    private RunClaim claim(Run run, String token) {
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
                history(run),
                lease,
                new ReportShape(type.type(), type.version(), type.schema()));
    }

    /** A replay is given the reports of the run that it repeats, as they were when that run was requested. */
    private List<StageReport> history(Run run) {
        if (run.replayOf() == null) {
            return reports.history(run.task());
        }
        var repeated = repository.find(run.replayOf())
                .orElseThrow(() -> new IllegalStateException("There is no run " + run.replayOf()));
        return reports.history(repeated.task(), replays.requestedAt(repeated.id()));
    }

    /** An attempt whose lease ran out, as it was before the run changed. */
    private record Lost(Run run, int attempt, Instant claimedAt, Instant leaseUntil) {

        static Lost of(Run run) {
            return new Lost(run, run.attempt(), run.claimedAt(), run.leaseUntil());
        }
    }
}
