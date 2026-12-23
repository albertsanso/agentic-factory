package dev.asf.agentexecution.core.application.finishrun;

import dev.asf.agentexecution.core.ArtifactContents;
import dev.asf.agentexecution.core.ArtifactNames;
import dev.asf.agentexecution.core.RunArtifacts;
import dev.asf.agentexecution.core.SandboxCleaner;
import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.AttemptOutcome;
import dev.asf.agentexecution.core.domain.model.ChangePolicy;
import dev.asf.agentexecution.core.domain.model.FailureCause;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.model.RunOutcome;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.agentexecution.core.domain.port.RunTimeline;
import dev.asf.agentexecution.core.domain.port.ToolCallRepository;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.knowledge.api.ArtifactRejectedException;
import dev.asf.platform.kernel.RunId;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Takes the changes from the sandbox itself, so that what is stored is what the tools did, not what the
 * agent says it did. The report and the changes are stored as artifacts before the run ends; a repeat of the
 * report stores none again. If the sandbox cannot be read, this throws and the run stays open: the worker
 * reports again, and when that does not help the lease expires and another attempt starts over.
 *
 * <p>For an agent version whose changes are discarded, the sandbox is never asked for them.
 */
public class FinishRunCommandHandler extends DomainCommandHandler<FinishRunCommand> {

    private final RunRepository repository;
    private final SandboxApi sandboxes;
    private final SandboxCleaner cleaner;

    private final ToolCallRepository toolCalls;
    private final AgentVersionRepository agents;
    private final RunArtifacts artifacts;
    private final RunTimeline timeline;
    private final Clock clock;

    public FinishRunCommandHandler(
            RunRepository repository,
            ToolCallRepository toolCalls,
            SandboxApi sandboxes,
            SandboxCleaner cleaner,
            AgentVersionRepository agents,
            RunArtifacts artifacts) {
        this(repository, toolCalls, sandboxes, cleaner, agents, artifacts, RunTimeline.NONE, Clock.systemUTC());
    }

    public FinishRunCommandHandler(
            RunRepository repository,
            ToolCallRepository toolCalls,
            SandboxApi sandboxes,
            SandboxCleaner cleaner,
            AgentVersionRepository agents,
            RunArtifacts artifacts,
            RunTimeline timeline,
            Clock clock) {
        this.agents = agents;
        this.artifacts = artifacts;
        this.toolCalls = toolCalls;
        this.timeline = timeline;
        this.clock = clock;
        this.repository = repository;
        this.sandboxes = sandboxes;
        this.cleaner = cleaner;
    }

    @Override
    public DomainCommandResponse handle(FinishRunCommand command) {
        finish(command.runId(), command.attempt(), command.outcome());
        return DomainCommandResponse.successResponse(command.runId());
    }

    private void finish(RunId runId, int attempt, RunOutcome outcome) {
        var held = repository.find(runId).filter(run -> run.isHeldBy(attempt));
        if (held.isEmpty()) {
            return;
        }
        var ended = timeline.inAttempt(
                held.get(), RunTimeline.Step.REPORT, () -> end(held.get(), attempt, outcome));
        // Empty if the claim ended since it was checked; then whoever ended it has told.
        ended.ifPresent(run -> {
            toolCalls.deleteResults(run.id(), attempt);
            var now = clock.instant();
            timeline.attemptEnded(run, attempt, run.claimedAt(), now, outcome(run));
            timeline.runEnded(run, now);
        });
    }

    private Optional<Run> end(Run held, int attempt, RunOutcome outcome) {
        var runId = held.id();
        if (!held.workspaceOpened()) {
            outcome = withStoredReport(held, attempt, outcome);
            return store(runId, attempt, outcome);
        }
        var sandbox = new SandboxId(runId, attempt);
        // Before the changes are collected: what the proxy still holds must not depend on the sandbox ending well.
        cleaner.drainEgress(sandbox);
        RunChanges changes = null;
        if (!(outcome instanceof RunOutcome.Failed) && version(held).changes() == ChangePolicy.COLLECT) {
            try {
                changes = sandboxes
                        .changes(sandbox)
                        .map(c -> new RunChanges(c.baseCommit(), c.patch()))
                        .orElseThrow(() -> new SandboxException(
                                Reason.LOST, "The sandbox was lost before its changes were collected"));
            } catch (SandboxException e) {
                if (e.reason() != Reason.REJECTED) {
                    throw e;
                }
                outcome = new RunOutcome.Failed(e.getMessage(), FailureCause.AGENT);
            }
        }
        var checked = withStoredReport(held, attempt, outcome);
        if (checked instanceof RunOutcome.Failed) {
            // A run that fails leaves no change behind.
            changes = null;
        }
        if (changes != null) {
            artifacts.storeChanges(held, attempt, changes);
        }
        var ended = store(runId, attempt, checked);
        // Drained before the changes were collected; what the agent left running since then is not waited for.
        cleaner.destroyDrained(sandbox);
        return ended;
    }

    /**
     * Stores the report of a run that succeeded or found defects as an artifact of the type of its agent version,
     * which validates it. A report that breaks its schema fails the run, whatever the worker said: the worker may be
     * wrong or out of date.
     */
    private RunOutcome withStoredReport(Run run, int attempt, RunOutcome outcome) {
        var report = switch (outcome) {
            case RunOutcome.Succeeded s -> s.report() != null ? s.report() : ArtifactContents.report(s.output(), false);
            case RunOutcome.DefectsFound d -> d.report() != null ? d.report() : ArtifactContents.report(d.findings(), true);
            case RunOutcome.Failed _ -> null;
        };
        if (report == null) {
            return outcome;
        }
        var produces = version(run).produces();
        var problem = produces.type().equals(ArtifactNames.SPECIFICATION)
                ? specificationProblem(report, outcome)
                : ArtifactContents.findingsProblem(report);
        if (problem.isPresent()) {
            return new RunOutcome.Failed(problem.get(), FailureCause.AGENT);
        }
        try {
            artifacts.storeReport(run, attempt, produces, report, outcome instanceof RunOutcome.DefectsFound);
            if (outcome instanceof RunOutcome.DefectsFound defects && defects.report() != null) {
                // The same text as later runs read, so that the findings reach whoever gets the defects.
                return new RunOutcome.DefectsFound(
                        defects.summary(),
                        ArtifactContents.reportText(report.getBytes(StandardCharsets.UTF_8)),
                        defects.risk(),
                        report);
            }
            return outcome;
        } catch (ArtifactRejectedException e) {
            return new RunOutcome.Failed(e.getMessage(), FailureCause.AGENT);
        }
    }

    /** Nothing was built yet that could have defects; a version that nobody can approve must not be stored. */
    private static Optional<String> specificationProblem(String report, RunOutcome outcome) {
        return outcome instanceof RunOutcome.DefectsFound
                ? Optional.of("An agent that writes a specification cannot report defects")
                : ArtifactContents.specificationProblem(report);
    }

    private AgentVersion version(Run run) {
        return agents.find(run.task().agentRole(), run.agentVersion())
                .orElseThrow(() -> new IllegalStateException("No published version %s of the agent role '%s'"
                        .formatted(run.agentVersion(), run.task().agentRole())));
    }

    /** The claim may have ended since it was checked; then the run ignores this. */
    private Optional<Run> store(RunId runId, int attempt, RunOutcome outcome) {
        var ended = new AtomicReference<Run>();
        repository.update(runId, run -> {
            var finished = run.finish(attempt, outcome);
            if (finished) {
                ended.set(run);
            }
            return finished;
        });
        return Optional.ofNullable(ended.get());
    }

    private static AttemptOutcome outcome(Run run) {
        return switch (run.result()) {
            case RunOutcome.Succeeded _ -> AttemptOutcome.SUCCEEDED;
            case RunOutcome.DefectsFound _ -> AttemptOutcome.DEFECTS_FOUND;
            case RunOutcome.Failed _ -> AttemptOutcome.FAILED;
        };
    }
}
