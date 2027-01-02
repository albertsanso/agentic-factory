package dev.asf.agentexecution.core.application.finishrun;

import dev.asf.agentexecution.core.ConflictMarkers;
import dev.asf.agentexecution.core.ScopeProposalDetails;
import dev.asf.agentexecution.core.SpecificationDetails;
import dev.asf.agentexecution.core.Specifications;
import dev.asf.agentexecution.core.domain.model.TaskMerge;
import dev.asf.agentexecution.core.domain.port.TaskMergeRepository;
import java.util.List;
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
import dev.asf.agentexecution.core.domain.port.Replays;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.agentexecution.core.domain.port.RunTimeline;
import dev.asf.agentexecution.core.domain.port.ToolCallRepository;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.knowledge.api.ArtifactRejectedException;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.BriefView;
import dev.asf.workmanagement.api.IterationApi;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemView;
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
 * <p>For an agent version whose changes are discarded, the sandbox is never asked for them. Only for a plan it is, as it
 * knows the commit that was planned on, and the changes themselves are thrown away.
 *
 * <p>The change of a run of a task is stored apart from that of the work item, until it is merged.
 */
public class FinishRunCommandHandler extends DomainCommandHandler<FinishRunCommand> {

    private final RunRepository repository;
    private final SandboxApi sandboxes;
    private final SandboxCleaner cleaner;

    private final ToolCallRepository toolCalls;
    private final AgentVersionRepository agents;
    private final RunArtifacts artifacts;
    private final Specifications specifications;
    private final TaskMergeRepository merges;
    private final WorkItemApi workItems;
    private final IterationApi iterations;
    private final RunTimeline timeline;
    private final Clock clock;
    private final Replays replays;

    public FinishRunCommandHandler(
            RunRepository repository,
            ToolCallRepository toolCalls,
            SandboxApi sandboxes,
            SandboxCleaner cleaner,
            AgentVersionRepository agents,
            RunArtifacts artifacts,
            Specifications specifications,
            TaskMergeRepository merges,
            WorkItemApi workItems,
            IterationApi iterations) {
        this(repository, toolCalls, sandboxes, cleaner, agents, artifacts, specifications, merges, workItems, iterations,
                RunTimeline.NONE, Clock.systemUTC(), Replays.NONE);
    }

    public FinishRunCommandHandler(
            RunRepository repository,
            ToolCallRepository toolCalls,
            SandboxApi sandboxes,
            SandboxCleaner cleaner,
            AgentVersionRepository agents,
            RunArtifacts artifacts,
            Specifications specifications,
            TaskMergeRepository merges,
            WorkItemApi workItems,
            IterationApi iterations,
            RunTimeline timeline,
            Clock clock,
            Replays replays) {
        this.replays = replays;
        this.agents = agents;
        this.artifacts = artifacts;
        this.specifications = specifications;
        this.merges = merges;
        this.workItems = workItems;
        this.iterations = iterations;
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
            if (resolvesConflict(held) && !(outcome instanceof RunOutcome.Failed)) {
                // Taken for a run without changes, it would leave out the task whose changes are in conflict.
                outcome = new RunOutcome.Failed(
                        "The run did not look at the conflict that it had to resolve", FailureCause.AGENT);
            }
            outcome = withStoredReport(held, attempt, outcome, null);
            return store(runId, attempt, outcome);
        }
        var sandbox = new SandboxId(runId, attempt);
        // Before the changes are collected: what the proxy still holds must not depend on the sandbox ending well.
        cleaner.drainEgress(sandbox);
        RunChanges changes = null;
        var version = version(held);
        var plans = version.produces().type().equals(ArtifactNames.PLAN);
        if (!(outcome instanceof RunOutcome.Failed) && (plans || version.changes() == ChangePolicy.COLLECT)) {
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
        outcome = withoutConflicts(held, outcome, changes);
        var checked = withStoredReport(held, attempt, outcome, changes == null ? null : changes.baseCommit());
        if (checked instanceof RunOutcome.Failed) {
            // A run that fails leaves no change behind.
            changes = null;
        }
        if (changes != null && !plans) {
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
     *
     * @param baseCommit that of the sandbox, or null if the run opened none or it was not asked
     */
    private RunOutcome withStoredReport(Run run, int attempt, RunOutcome outcome, String baseCommit) {
        var report = switch (outcome) {
            case RunOutcome.Succeeded s -> s.report() != null ? s.report() : ArtifactContents.report(s.output(), false);
            case RunOutcome.DefectsFound d -> d.report() != null ? d.report() : ArtifactContents.report(d.findings(), true);
            case RunOutcome.Failed _ -> null;
        };
        if (report == null) {
            return outcome;
        }
        var produces = version(run).produces();
        var problem = switch (produces.type()) {
            case ArtifactNames.SPECIFICATION -> specificationProblem(run, report, outcome);
            case ArtifactNames.PLAN -> planProblem(run, report, outcome, baseCommit);
            case ArtifactNames.SCOPE_PROPOSAL -> proposalProblem(run, report, outcome);
            case ArtifactNames.RELEASE_NOTES -> outcome instanceof RunOutcome.DefectsFound
                    ? Optional.of("An agent that writes release notes cannot report defects")
                    : Optional.<String>empty();
            // A diagnosis says what is wrong; there is no work that it could send back.
            case ArtifactNames.DIAGNOSIS -> outcome instanceof RunOutcome.DefectsFound
                    ? Optional.of("An agent that writes a diagnosis cannot report defects")
                    : Optional.<String>empty();
            case ArtifactNames.INCIDENT_REPORT -> outcome instanceof RunOutcome.DefectsFound
                    ? Optional.of("An agent that writes an incident report cannot report defects")
                    : Optional.<String>empty();
            default -> ArtifactContents.findingsProblem(report);
        };
        if (problem.isPresent()) {
            return new RunOutcome.Failed(problem.get(), FailureCause.AGENT);
        }
        try {
            if (produces.type().equals(ArtifactNames.PLAN)) {
                artifacts.storePlan(run, attempt, produces, report, baseCommit);
                return outcome;
            }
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
    private Optional<String> specificationProblem(Run run, String report, RunOutcome outcome) {
        if (outcome instanceof RunOutcome.DefectsFound) {
            return Optional.of("An agent that writes a specification cannot report defects");
        }
        // A trial has an ID that names no work item.
        var required = workItems.find(workItemOf(run))
                .map(WorkItemView::requirement)
                .map(WorkItemView.Requirement::criteria)
                .orElse(List.of());
        // A project that needs a specification of its own for work of a campaign still keeps the criteria of the brief.
        var brief = workItems.brief(workItemOf(run))
                .filter(found -> !found.fromBrief())
                .map(found -> found.criteria().stream().map(BriefView.Criterion::id).toList())
                .orElse(List.of());
        return ArtifactContents.specificationProblem(report, required)
                .or(() -> ArtifactContents.specificationProblem(report, brief, "brief"));
    }

    private Optional<String> planProblem(Run run, String plan, RunOutcome outcome, String baseCommit) {
        if (outcome instanceof RunOutcome.DefectsFound) {
            return Optional.of("An agent that writes a plan cannot report defects");
        }
        if (baseCommit == null) {
            return Optional.of("The plan was made without looking at the repository, so it names no commit to start from");
        }
        var versions = specifications.of(workItemOf(run));
        if (run.replayOf() != null) {
            // The specification of that time: a later one may have other criteria.
            var requested = replays.requestedAt(run.replayOf());
            versions = versions.stream()
                    .filter(version -> version.createdAt().isBefore(requested))
                    .toList();
        }
        return ArtifactContents.planProblem(
                plan,
                versions.isEmpty()
                        ? List.of()
                        : versions.getLast().content().criteria().stream()
                                .map(SpecificationDetails.Criterion::id)
                                .toList());
    }

    /** The work item whose requirement and specification the result of a run is held against. */
    private WorkItemId workItemOf(Run run) {
        return run.replayOf() == null
                ? run.task().workItemId()
                : repository.find(run.replayOf())
                        .orElseThrow(() -> new IllegalStateException("There is no run " + run.replayOf()))
                        .task()
                        .workItemId();
    }

    private Optional<String> proposalProblem(Run run, String proposal, RunOutcome outcome) {
        if (outcome instanceof RunOutcome.DefectsFound) {
            return Optional.of("An agent that proposes a scope cannot report defects");
        }
        return ArtifactContents.scopeProposalProblem(
                proposal,
                iterations.candidates(run.task().workItemId()).stream()
                        .map(one -> new ScopeProposalDetails.Candidate(
                                one.requirement(), one.criteria(), one.open(), one.split()))
                        .toList());
    }

    /** A run that was to resolve a conflict fails if markers are left in a file that was in conflict. */
    private RunOutcome withoutConflicts(Run run, RunOutcome outcome, RunChanges changes) {
        if (changes == null || !resolvesConflict(run) || outcome instanceof RunOutcome.Failed) {
            return outcome;
        }
        var files = merges.find(run.task().start().merge()).map(TaskMerge::files).orElse(List.of());
        var left = ConflictMarkers.left(changes.patch(), files);
        return left.isEmpty()
                ? outcome
                : new RunOutcome.Failed(
                        "Conflict markers are left in " + String.join(", ", left), FailureCause.AGENT);
    }

    private static boolean resolvesConflict(Run run) {
        return run.task().start() != null && run.task().start().merge() != null;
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
            var finished = run.finish(attempt, outcome, clock.instant());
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
