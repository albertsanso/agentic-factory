package dev.asf.controlplane;

import dev.asf.operations.api.HotfixStarted;
import dev.asf.operations.api.IncidentClosed;
import dev.asf.operations.api.ActionNotStarted;
import dev.asf.operations.api.ActionRequested;
import dev.asf.operations.api.ActionRefused;
import dev.asf.operations.api.RunbookApproved;
import dev.asf.operations.api.IncidentOpened;
import dev.asf.operations.api.IncidentPrepared;
import dev.asf.operations.api.IncidentReported;
import dev.asf.agentexecution.api.TaskMergeConflict;
import dev.asf.agentexecution.api.TaskMergeFailed;
import dev.asf.agentexecution.api.TaskMerged;
import dev.asf.workmanagement.api.PlanCreated;
import dev.asf.workmanagement.api.TasksBlocked;
import dev.asf.workmanagement.api.TasksFinished;
import dev.asf.agentexecution.api.AgentCanaryEnded;
import dev.asf.agentexecution.api.AgentCanaryStarted;
import dev.asf.agentexecution.api.AgentVersionApproved;
import dev.asf.agentexecution.api.AgentVersionDeclined;
import dev.asf.agentexecution.api.AgentVersionPublished;
import dev.asf.agentexecution.api.AgentVersionReleased;
import dev.asf.agentexecution.api.DefectsFound;
import dev.asf.agentexecution.api.ExternalToolApproved;
import dev.asf.agentexecution.api.ExternalToolWithdrawn;
import dev.asf.agentexecution.api.ExternalToolWithheld;
import dev.asf.agentexecution.api.ModelUsageRecorded;
import dev.asf.agentexecution.api.ProposalEnded;
import dev.asf.agentexecution.api.RunCompleted;
import dev.asf.agentexecution.api.RunFailed;
import dev.asf.agentexecution.api.RunStarted;
import dev.asf.agentexecution.api.ToolInvoked;
import dev.asf.agentexecution.api.TrialEnded;
import dev.asf.agentexecution.api.ReplayEnded;
import dev.asf.agentexecution.api.ReplayRequested;
import dev.asf.agentexecution.api.ReplayStopped;
import dev.asf.agentexecution.api.TranscriptRead;
import dev.asf.changedelivery.api.BaseBranchBroken;
import dev.asf.changedelivery.api.BuildJudged;
import dev.asf.changedelivery.api.BuildRepeated;
import dev.asf.changedelivery.api.DeliveryFailed;
import dev.asf.changedelivery.api.DiagnosisPosted;
import dev.asf.changedelivery.api.DiagnosisPrepared;
import dev.asf.changedelivery.api.PullRequestClosed;
import dev.asf.changedelivery.api.PullRequestFeedback;
import dev.asf.changedelivery.api.PullRequestMerged;
import dev.asf.changedelivery.api.PullRequestImported;
import dev.asf.changedelivery.api.ReleaseRequested;
import dev.asf.changedelivery.api.ReleaseCancelled;
import dev.asf.changedelivery.api.ReleaseChanged;
import dev.asf.changedelivery.api.ReleaseDecided;
import dev.asf.changedelivery.api.ReleasePrepared;
import dev.asf.changedelivery.api.ReleaseSigned;
import dev.asf.changedelivery.api.ReleaseTagged;
import dev.asf.changedelivery.api.ChangesDeployed;
import dev.asf.changedelivery.api.DeploymentRecorded;
import dev.asf.changedelivery.api.ProductionDeployed;
import dev.asf.changedelivery.api.ReleaseDeployed;
import dev.asf.changedelivery.api.ReleaseStatementMade;
import dev.asf.changedelivery.api.ReleaseStatementWithdrawn;
import dev.asf.changedelivery.api.ReleaseSubmitted;
import dev.asf.changedelivery.api.ReleaseTakenBack;
import dev.asf.changedelivery.api.PullRequestOpened;
import dev.asf.changedelivery.api.ReviewPosted;
import dev.asf.governance.api.BudgetChanged;
import dev.asf.governance.api.BudgetExceeded;
import dev.asf.governance.api.GateDecided;
import dev.asf.governance.api.GateRequested;
import dev.asf.governance.api.AutomaticMergingResumed;
import dev.asf.governance.api.AutomaticMergingStopped;
import dev.asf.governance.api.MergeDrawn;
import dev.asf.governance.api.MergeReviewed;
import dev.asf.governance.api.PolicyActivated;
import dev.asf.governance.core.domain.model.ActorSource;
import dev.asf.knowledge.api.ArtifactStored;
import dev.asf.operations.api.DeploymentRegressed;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.messaging.EventReplayed;
import dev.asf.preview.api.PreviewEnded;
import dev.asf.preview.api.PreviewStarted;
import dev.asf.preview.api.PreviewVersionShown;
import dev.asf.projectworkflow.api.ProjectChanged;
import dev.asf.projectworkflow.api.ProjectSetUp;
import dev.asf.projectworkflow.api.ProjectSettingChange;
import dev.asf.projectworkflow.api.WorkflowVersionPublished;
import dev.asf.projectworkflow.api.WorkflowVersionRetired;
import dev.asf.quality.api.EvaluationEnded;
import dev.asf.quality.api.EvaluationRequested;
import dev.asf.quality.api.FindingAccepted;
import dev.asf.quality.api.StageVerified;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.EventTypes;
import dev.asf.workmanagement.api.DeliveryRequested;
import dev.asf.workmanagement.api.IntentReceived;
import dev.asf.workmanagement.api.CampaignEnded;
import dev.asf.workmanagement.api.CampaignRepositoryLeftOut;
import dev.asf.workmanagement.api.CampaignResumed;
import dev.asf.workmanagement.api.CampaignStarted;
import dev.asf.workmanagement.api.CampaignStopped;
import dev.asf.workmanagement.api.IterationClosed;
import dev.asf.workmanagement.api.IterationEnded;
import dev.asf.workmanagement.api.IterationPlanned;
import dev.asf.workmanagement.api.IterationStarted;
import dev.asf.workmanagement.api.ScopeDecided;
import dev.asf.workmanagement.api.ScopeSubmitted;
import dev.asf.workmanagement.api.RequirementArranged;
import dev.asf.workmanagement.api.RequirementSplit;
import dev.asf.workmanagement.api.RequirementStarted;
import dev.asf.workmanagement.api.RequirementWritten;
import dev.asf.workmanagement.api.DiagnosisRequested;
import dev.asf.workmanagement.api.ReviewRequested;
import dev.asf.workmanagement.api.ReworkRoundStarted;
import dev.asf.workmanagement.api.StageRequested;
import dev.asf.workmanagement.api.WorkItemActionTaken;
import dev.asf.workmanagement.api.WorkItemBlocked;
import dev.asf.workmanagement.api.WorkItemCancelled;
import dev.asf.workmanagement.api.WorkItemDone;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Which events become entries of the journal, and which fields of each. A mapping names every field that it takes
 * and never the payload: findings, comments, feedback text and reasons are content, and the journal holds none.
 * An event that is neither mapped nor excluded fails {@code AuditEventsTest}, so a new event needs a decision.
 */
final class AuditEvents {

    /** What an entry is made of. */
    record Mapped(
            String type, WorkItemId workItemId, RunId runId, String actor, ActorSource source, Map<String, Object> detail) {}

    /** Events without an entry, each with its reason. */
    static final Map<Class<? extends DomainEvent>, String> EXCLUDED = Map.of(
            ToolInvoked.class,
            "Up to two events for each of up to 500 calls per attempt, and tool_call keeps the same facts",
            ChangesDeployed.class,
            "Worked out from the commits of a deployment, which ProductionDeployed records");

    /**
     * The simple names of events that an earlier release recorded and this one has removed or renamed. Without its
     * name here, an event that is still pending at the upgrade waits for ever, and the cleanup warns about it. A name
     * can go once no release is in use that could have recorded it.
     */
    static final Set<String> RETIRED = Set.of();

    private static final Map<Class<? extends DomainEvent>, Function<DomainEvent, Mapped>> MAPPINGS = new LinkedHashMap<>();

    static {
        map(IntentReceived.class, e -> entry(
                e, e.workItemId(), null, e.requester(), e.requester() == null ? null : ActorSource.API));
        map(DiagnosisRequested.class, e -> {
            // The factory asks for the diagnoses of watched branches itself: no person is named then.
            var person = e.requester() == null || e.pullRequest() == null ? null : e.requester();
            return entry(
                    e, e.workItemId(), null, person, person == null ? null : ActorSource.API,
                    "repository", e.repository(), "pullRequest", e.pullRequest(), "commit", e.commit());
        });
        map(ReviewRequested.class, e -> entry(
                e, e.workItemId(), null, e.requester(), e.requester() == null ? null : ActorSource.API,
                "repository", e.repository(), "pullRequest", e.pullRequest()));
        // A build has no work item; its checks are names, and nothing of their output.
        map(BuildRepeated.class, e -> entry(
                e, null, null, null, null,
                "repository", e.github(), "commit", e.commit(), "checks", String.join(", ", e.checks())));
        map(BuildJudged.class, e -> entry(
                e, null, null, null, null,
                "repository", e.github(), "commit", e.commit(), "state", e.state(), "repeated", e.repeated(),
                "checks", String.join(", ", e.checks())));
        map(BaseBranchBroken.class, e -> entry(
                e, null, null, null, null,
                "repository", e.repository(), "branch", e.branch(), "commit", e.commit()));
        map(DiagnosisPrepared.class, e -> entry(e, e.workItemId(), null, null, null));
        // What was posted, and nothing of its text.
        map(DiagnosisPosted.class, e -> entry(
                e, e.workItemId(), e.runId(), null, null,
                "repository", e.repository(), "commit", e.commit(), "url", e.url(), "flaky", e.flaky()));
        map(PullRequestImported.class, e -> entry(e, e.workItemId(), null, null, null));
        map(ReleaseRequested.class, e -> entry(e, null, null, null, null, "project", e.project(), "release", e.number()));
        // Releases: the version, the digest and which open points, and nothing of notes, statements or comments.
        map(ReleasePrepared.class, e -> release(e, e.actor(), e.project(), e.number(), e.version()));
        map(ReleaseChanged.class, e -> release(e, e.actor(), e.project(), e.number(), e.version()));
        map(ReleaseStatementMade.class, e -> release(
                e, e.actor(), e.project(), e.number(), e.version(), "covers", String.join(", ", e.covers())));
        map(ReleaseStatementWithdrawn.class, e -> release(
                e, e.actor(), e.project(), e.number(), e.version(), "covers", String.join(", ", e.covers())));
        map(ReleaseSubmitted.class, e -> release(
                e, e.actor(), e.project(), e.number(), e.version(), "digest", e.digest()));
        map(ReleaseTakenBack.class, e -> release(e, e.actor(), e.project(), e.number(), e.version()));
        map(ReleaseDecided.class, e -> release(
                e, e.actor(), e.project(), e.number(), e.version(),
                "approved", e.approved(), "role", e.role(), "signed", e.signed(), "digest", e.digest()));
        map(ReleaseSigned.class, e -> release(
                e, null, e.project(), e.number(), e.version(), "digest", e.digest()));
        map(ReleaseTagged.class, e -> release(
                e, null, e.project(), e.number(), e.version(), "digest", e.digest(), "repository", e.repository()));
        map(DeploymentRecorded.class, e -> release(
                e, e.actor(), e.project(), e.number(), e.version(), "digest", e.digest(),
                "repository", e.repository(), "environment", e.environment(),
                "source", e.actor() == null ? "platform" : "reported"));
        map(ProductionDeployed.class, e -> entry(
                e, null, null, e.actor(), e.actor() == null ? null : ActorSource.API,
                "repository", e.repository(), "commit", e.commit(),
                "source", e.actor() == null ? "platform" : "reported"));
        map(DeploymentRegressed.class, e -> entry(
                e, null, null, null, null, "repository", e.repository(), "commit", e.commit()));
        map(RunbookApproved.class, e -> entry(
                e, null, null, e.person(), ActorSource.API,
                "runbook", e.runbook(), "version", e.version(), "repository", e.repository(), "digest", e.digest()));
        map(ActionRequested.class, e -> entry(
                e, e.workItemId(), null, null, null, "incident", e.incidentId(), "repository", e.repository(),
                "runbook", e.runbook(), "version", e.version(), "action", e.action()));
        map(ActionNotStarted.class, e -> entry(
                e, null, null, null, null, "incident", e.incidentId(), "repository", e.repository(),
                "action", e.action(), "state", e.state()));
        map(IncidentClosed.class, e -> entry(
                e, null, null, e.person(), ActorSource.API,
                "incident", e.incidentId(), "repository", e.repository()));
        map(HotfixStarted.class, e -> entry(
                e, e.workItemId(), null, e.person(), ActorSource.API,
                "incident", e.incidentId(), "repository", e.repository()));
        map(ActionRefused.class, e -> entry(
                e, null, null, null, null,
                "incident", e.incidentId(), "repository", e.repository(), "action", e.action()));
        map(IncidentOpened.class, e -> entry(
                e, null, null, null, null, "incident", e.incidentId(), "repository", e.repository()));
        map(IncidentPrepared.class, e -> entry(e, e.workItemId(), null, null, null, "incident", e.incidentId()));
        map(IncidentReported.class, e -> entry(
                e, e.workItemId(), e.runId(), null, null, "incident", e.incidentId()));
        map(ReleaseDeployed.class, e -> release(
                e, null, e.project(), e.number(), e.version(),
                "repository", e.repository(), "environment", e.environment()));
        map(ReleaseCancelled.class, e -> release(e, e.actor(), e.project(), e.number(), e.version()));
        map(ReviewPosted.class, e -> entry(
                e, e.workItemId(), e.runId(), null, null,
                "number", e.number(), "url", e.url(), "commit", e.commit()));
        map(WorkItemActionTaken.class, e -> entry(
                e, e.workItemId(), null, e.actor(), ActorSource.API, "action", e.action()));
        map(StageRequested.class, e -> entry(e, e.workItemId(), e.runId(), null, null, "stage", e.stage()));
        map(RunStarted.class, e -> entry(
                e, e.workItemId(), e.runId(), null, null,
                "stage", e.stage(), "attempt", e.attempt(), "agentRole", e.agentRole(),
                "agentVersion", e.agentVersion(), "task", e.task()));
        map(RunCompleted.class, e -> entry(
                e, e.workItemId(), e.runId(), null, null,
                "stage", e.stage(), "agentRole", e.agentRole(), "attempts", e.attempts(),
                "task", e.task()));
        map(DefectsFound.class, e -> entry(
                e, e.workItemId(), e.runId(), null, null,
                "stage", e.stage(), "agentRole", e.agentRole(), "attempts", e.attempts(),
                "task", e.task()));
        map(RunFailed.class, e -> entry(
                e, e.workItemId(), e.runId(), null, null,
                "stage", e.stage(), "agentRole", e.agentRole(), "attempts", e.attempts(),
                "task", e.task()));
        // Of a plan and its tasks only the numbers and IDs: their texts are what agents wrote. What the work item waits for
        // while tasks run looks like a run and is none, so it is a detail.
        map(PlanCreated.class, e -> entry(e, e.workItemId(), e.runId(), null, null, "tasks", e.tasks()));
        map(TaskMerged.class, e -> entry(
                e, e.workItemId(), e.runId(), null, null,
                "stage", e.stage(), "task", e.task(), "mergeId", e.mergeId()));
        map(TaskMergeConflict.class, e -> entry(
                e, e.workItemId(), e.runId(), null, null,
                "stage", e.stage(), "task", e.task(), "mergeId", e.mergeId(), "files", e.files().size()));
        map(TaskMergeFailed.class, e -> entry(
                e, e.workItemId(), e.runId(), null, null,
                "stage", e.stage(), "task", e.task(), "mergeId", e.mergeId()));
        map(TasksFinished.class, e -> entry(
                e, e.workItemId(), null, null, null, "stage", e.stage(), "pass", e.runId().value()));
        map(TasksBlocked.class, e -> entry(
                e, e.workItemId(), null, null, null, "stage", e.stage(), "pass", e.runId().value()));
        // A trial has no work item: its ID stands for one.
        map(TrialEnded.class, e -> entry(
                e, e.trialId(), e.runId(), null, null,
                "outcome", e.outcome(), "cause", e.cause(), "attempts", e.attempts()));
        // Nor has a replay: who asked for it and who stopped it, and which run it repeats.
        map(ReplayRequested.class, e -> entry(
                e, new WorkItemId(e.runId().value()), e.runId(), e.actor(), ActorSource.API,
                "replayOf", e.replayOf().value()));
        map(ReplayStopped.class, e -> entry(
                e, new WorkItemId(e.runId().value()), e.runId(), e.actor(), ActorSource.API,
                "replayOf", e.replayOf().value()));
        map(ReplayEnded.class, e -> entry(
                e, new WorkItemId(e.runId().value()), e.runId(), null, null,
                "replayOf", e.replayOf().value(), "outcome", e.outcome(), "attempts", e.attempts()));
        // Nor has a proposal. Why it failed is what an agent or a check wrote, so it stays out.
        map(ProposalEnded.class, e -> entry(
                e, e.proposalId(), e.runId(), null, null, "outcome", e.outcome(), "attempts", e.attempts()));
        map(ModelUsageRecorded.class, e -> entry(
                e, e.workItemId(), e.runId(), null, null,
                "callId", e.callId(), "stage", e.stage(), "agentRole", e.agentRole(),
                "contentSha256", e.contentSha256()));
        map(EventReplayed.class, e -> entry(
                e, e.workItemId(), null, e.actor(), ActorSource.API,
                "replayedEventId", e.replayedEventId(), "replayedType", e.replayedType()));
        map(EvaluationRequested.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API,
                "evaluationId", e.evaluationId(), "role", e.role(), "version", e.version()));
        map(EvaluationEnded.class, e -> entry(
                e, null, null, null, null,
                "evaluationId", e.evaluationId(), "role", e.role(), "version", e.version(),
                "complete", e.complete()));
        map(AgentVersionReleased.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API,
                "role", e.role(), "version", e.version(), "evaluated", e.evaluated()));
        // The names of the changed settings, and neither the prompt nor a reason.
        map(AgentVersionPublished.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API,
                "role", e.role(), "version", e.version(), "base", e.base(),
                "changedSettings", String.join(", ", e.changedSettings()), "waiting", e.waiting()));
        map(AgentVersionApproved.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API, "role", e.role(), "version", e.version()));
        map(AgentVersionDeclined.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API, "role", e.role(), "version", e.version()));
        // Names and digests of external tools, and nothing that their servers or people wrote about them.
        map(ExternalToolWithheld.class, e -> entry(
                e, null, null, null, null,
                "tool", e.tool(), "approvedDigest", e.approvedDigest(), "seenDigest", e.seenDigest()));
        map(ExternalToolApproved.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API, "tool", e.tool(), "digest", e.digest()));
        map(ExternalToolWithdrawn.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API, "tool", e.tool(), "digest", e.digest()));
        map(AgentCanaryStarted.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API,
                "canaryId", e.canaryId(), "role", e.role(), "version", e.version(), "evaluated", e.evaluated()));
        // Without a name, it fell back by itself.
        map(AgentCanaryEnded.class, e -> entry(
                e, null, null, e.actor(), e.actor() == null ? null : ActorSource.API,
                "canaryId", e.canaryId(), "role", e.role(), "version", e.version(), "outcome", e.outcome(),
                "exceeded", e.exceeded(), "workItems", e.workItems(), "blockedWorkItems", e.blockedWorkItems(),
                "runs", e.runs(), "failedRuns", e.failedRuns(), "averageCostUsd", e.averageCostUsd()));
        map(TranscriptRead.class, e -> entry(e, e.workItemId(), e.runId(), e.actor(), ActorSource.API));
        map(StageVerified.class, e -> entry(
                e, e.workItemId(), e.runId(), null, null,
                "verificationId", e.verificationId(), "stage", e.stage(), "verdict", e.verdict().name()));
        map(FindingAccepted.class, e -> entry(
                e, e.workItemId(), null, e.actor(), ActorSource.API, "fingerprint", e.fingerprint()));
        map(GateRequested.class, e -> entry(
                e, e.workItemId(), null, null, null, "gateId", e.gateId(), "stage", e.stage()));
        map(GateDecided.class, e -> entry(
                e, e.workItemId(), e.runId(), e.approver(), ActorSource.API,
                "gateId", e.gateId(), "stage", e.stage(), "approved", e.approved(), "signed", e.signed()));
        // The first activation is the system's own, so it names no person, as other entries of what the factory does.
        map(PolicyActivated.class, e -> entry(
                e, null, null,
                e.previous() == null ? null : e.actor(), e.previous() == null ? null : ActorSource.API,
                "version", e.version(), "previous", e.previous()));
        // Automatic merging: who used the switch, what was drawn and who decided, and no reason or description.
        map(AutomaticMergingStopped.class, e -> entry(e, null, null, e.actor(), ActorSource.API));
        map(AutomaticMergingResumed.class, e -> entry(e, null, null, e.actor(), ActorSource.API));
        map(MergeDrawn.class, e -> entry(e, e.workItemId(), null, null, null, "drawn", e.drawn()));
        map(MergeReviewed.class, e -> entry(
                e, e.workItemId(), null, e.actor(), ActorSource.API, "result", e.defect() ? "DEFECT" : "PASSED"));
        // Projects bind people, repositories and limits: names and amounts, and no content.
        map(ProjectSetUp.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API, settings(e.project(), e.changes())));
        map(ProjectChanged.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API, settings(e.project(), e.changes())));
        // Workflow versions from the portal: names, tiers and numbers, and no title, use or reason.
        map(WorkflowVersionPublished.class, e -> entry(e, null, null, e.actor(), ActorSource.API, published(e)));
        map(WorkflowVersionRetired.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API, "version", e.version()));
        // Requirements: numbers, versions and names, and nothing of what people wrote in them.
        map(RequirementWritten.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API,
                "project", e.project(), "requirement", e.number(), "version", e.version()));
        map(RequirementArranged.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API,
                "project", e.project(), "requirement", e.number(),
                "priority.from", e.priorityFrom(), "priority.to", e.priorityTo(),
                "owner.from", e.ownerFrom(), "owner.to", e.ownerTo(),
                "parent.from", e.parentFrom(), "parent.to", e.parentTo()));
        map(RequirementSplit.class, e -> entry(
                e, null, null, e.actor(), e.actor() == null ? null : ActorSource.API,
                "project", e.project(), "requirement", e.number(), "version", e.version(), "workItems", e.slices()));
        map(RequirementStarted.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API,
                "project", e.project(), "requirement", e.number(), "version", e.version()));
        // Iterations: numbers, digests, roles and names. Goals and comments stay out.
        map(IterationPlanned.class, e -> entry(
                e, null, null, e.actor(), e.actor() == null ? null : ActorSource.API,
                "project", e.project(), "iteration", e.iteration()));
        map(ScopeSubmitted.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API,
                "project", e.project(), "iteration", e.iteration(), "change", e.change(), "digest", e.digest()));
        map(ScopeDecided.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API,
                "project", e.project(), "iteration", e.iteration(), "change", e.change(),
                "approved", e.approved(), "role", e.role(), "digest", e.digest()));
        map(IterationStarted.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API,
                "project", e.project(), "iteration", e.iteration(), "requirements", e.requirements(),
                "endsAt", e.endsAt()));
        // Without a name, its time was over.
        map(IterationEnded.class, e -> entry(
                e, null, null, e.actor(), e.actor() == null ? null : ActorSource.API,
                "project", e.project(), "iteration", e.iteration()));
        map(IterationClosed.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API,
                "project", e.project(), "iteration", e.iteration(),
                "carriedOver", e.carriedOver(), "returned", e.returned()));
        // Campaigns: IDs, names of repositories, causes and figures, and neither a brief nor a reason. The factory stops and
        // ends without a person.
        map(CampaignStarted.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API,
                "campaign", e.campaign(), "repositories", e.repositories(), "briefSha256", e.briefSha256()));
        map(CampaignStopped.class, e -> entry(
                e, null, null, e.actor(), e.actor() == null ? null : ActorSource.API,
                "campaign", e.campaign(), "cause", e.cause(), "failed", e.failed(), "ended", e.ended(),
                "costUsd", e.costUsd(), "budgetUsd", e.budgetUsd()));
        map(CampaignResumed.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API, "campaign", e.campaign(), "excused", e.excused()));
        map(CampaignEnded.class, e -> entry(
                e, null, null, e.actor(), e.actor() == null ? null : ActorSource.API,
                "campaign", e.campaign(), "cancelledWork", e.cancelledWork()));
        map(CampaignRepositoryLeftOut.class, e -> entry(
                e, null, null, e.actor(), ActorSource.API, "campaign", e.campaign(), "repository", e.repository()));
        map(BudgetChanged.class, e -> entry(
                e, e.workItemId(), null, e.actor(), ActorSource.API,
                "workItemBudgetUsd", e.workItemBudgetUsd(), "runBudgetUsd", e.runBudgetUsd()));
        map(BudgetExceeded.class, e -> entry(
                e, e.workItemId(), e.runId(), null, null,
                "scope", e.scope(), "budgetUsd", e.budgetUsd(), "costUsd", e.costUsd()));
        map(ArtifactStored.class, e -> entry(
                e, e.workItemId(), e.runId(), null, null,
                "artifactId", e.artifactId(), "stage", e.stage(), "type", e.type(), "version", e.version()));
        map(DeliveryRequested.class, e -> entry(e, e.workItemId(), e.runId(), null, null));
        map(PullRequestOpened.class, e -> entry(
                e, e.workItemId(), e.runId(), null, null, "number", e.number(), "url", e.url()));
        map(PullRequestFeedback.class, e -> entry(
                e, e.workItemId(), e.runId(), null, null,
                "feedbackId", e.feedbackId(), "kinds", e.kinds(), "countsAsRound", e.countsAsRound()));
        // The account of the source host, not a user of the factory: the entry says so.
        // A merge by the factory names no person, and says what it rested on.
        map(PullRequestMerged.class, e -> entry(
                e, e.workItemId(), null,
                e.byTheFactory() ? null : e.mergedBy(),
                e.byTheFactory() || e.mergedBy() == null ? null : ActorSource.GITHUB,
                "mergeCommit", e.mergeCommit(),
                "automatic", e.byTheFactory() ? true : null,
                "head", e.grounds() == null ? null : e.grounds().head(),
                "tier", e.grounds() == null ? null : e.grounds().tier(),
                "policyVersion", e.grounds() == null ? null : e.grounds().policyVersion(),
                "checks", e.grounds() == null ? null : String.join(", ", e.grounds().checks())));
        map(PullRequestClosed.class, e -> entry(e, e.workItemId(), null, null, null));
        map(DeliveryFailed.class, e -> entry(e, e.workItemId(), e.runId(), null, null));
        map(ReworkRoundStarted.class, e -> entry(e, e.workItemId(), null, null, null, "cause", e.cause()));
        map(WorkItemBlocked.class, e -> entry(e, e.workItemId(), null, null, null));
        map(WorkItemCancelled.class, e -> entry(e, e.workItemId(), null, null, null));
        map(WorkItemDone.class, e -> entry(e, e.workItemId(), null, null, null));
        // Never the output of an application.
        map(PreviewStarted.class, e -> entry(e, e.workItemId(), null, e.startedBy(), ActorSource.API));
        map(PreviewVersionShown.class, e -> entry(
                e, e.workItemId(), null, null, null, "generation", e.generation(), "version", e.version()));
        map(PreviewEnded.class, e -> entry(
                e, e.workItemId(), null, e.stoppedBy(), e.stoppedBy() == null ? null : ActorSource.API,
                "reason", e.reason()));
    }

    private AuditEvents() {}

    private static Mapped release(
            DomainEvent event, String actor, String project, int number, String version, Object... more) {
        var fields = new ArrayList<>(List.<Object>of("project", project, "release", number, "version", version));
        // A value that is not known is null, and left out of the entry.
        fields.addAll(Arrays.asList(more));
        return entry(event, null, null, actor, actor == null ? null : ActorSource.API, fields.toArray());
    }

    /** Each changed setting with its old and new value, such as {@code riskClass.from} and {@code riskClass.to}. */
    private static Object[] published(WorkflowVersionPublished event) {
        var fields = new ArrayList<Object>(List.of(
                "version", event.version(),
                "base", event.base(),
                "lessControl", event.lessControl(),
                "projects", String.join(", ", event.projects())));
        for (var change : event.changes()) {
            fields.add(change.setting() + ".from");
            fields.add(change.from());
            fields.add(change.setting() + ".to");
            fields.add(change.to());
        }
        return fields.toArray();
    }

    private static Object[] settings(String project, List<ProjectSettingChange> changes) {
        var fields = new ArrayList<Object>(List.of("project", project));
        for (var change : changes) {
            fields.add(change.setting() + ".from");
            fields.add(change.from());
            fields.add(change.setting() + ".to");
            fields.add(change.to());
        }
        return fields.toArray();
    }

    static Optional<Mapped> of(DomainEvent event) {
        var mapping = MAPPINGS.get(event.getClass());
        if (mapping != null) {
            return Optional.of(mapping.apply(event));
        }
        if (EXCLUDED.containsKey(event.getClass())) {
            return Optional.empty();
        }
        throw new IllegalStateException(
                "The event " + event.getClass().getSimpleName() + " is neither mapped nor excluded in AuditEvents");
    }

    static boolean decided(Class<?> type) {
        return MAPPINGS.containsKey(type) || EXCLUDED.containsKey(type);
    }

    @SuppressWarnings("unchecked")
    /** What this release knows, for the relay: every event needs a decision here, so none can be missing. */
    static EventTypes types() {
        var known = new HashSet<Class<? extends DomainEvent>>(MAPPINGS.keySet());
        known.addAll(EXCLUDED.keySet());
        return EventTypes.of(known, RETIRED);
    }

    private static <E extends DomainEvent> void map(Class<E> type, Function<E, Mapped> mapping) {
        MAPPINGS.put(type, event -> mapping.apply((E) event));
    }

    private static Mapped entry(
            DomainEvent event,
            WorkItemId workItemId,
            RunId runId,
            String actor,
            ActorSource source,
            Object... detail) {
        var fields = new LinkedHashMap<String, Object>();
        for (int i = 0; i < detail.length; i += 2) {
            if (detail[i + 1] != null) {
                fields.put((String) detail[i], detail[i + 1]);
            }
        }
        return new Mapped(event.getClass().getSimpleName(), workItemId, runId, actor, source, fields);
    }

    /** For tests. */
    static Set<Class<? extends DomainEvent>> mapped() {
        return Set.copyOf(MAPPINGS.keySet());
    }
}
