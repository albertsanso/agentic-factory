package dev.asf.governance.core;

import dev.asf.changedelivery.api.PullRequestView;
import dev.asf.governance.core.domain.model.MergeSample;
import dev.asf.governance.core.domain.port.MergeSampleRepository;
import dev.asf.agentexecution.api.RunHistory;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.api.DeliveryStatus;
import dev.asf.changedelivery.api.ReleaseRecords;
import dev.asf.governance.core.domain.model.Gate;
import dev.asf.governance.core.domain.model.GateSubject;
import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.governance.core.domain.model.StoredAuditEntry;
import dev.asf.governance.core.domain.port.AuditEntryRepository;
import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.governance.core.domain.port.RiskAssessmentRepository;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.TaskApi;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemView;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Composes the provenance of a work item from the contexts that own the facts, and from the journal for what nobody
 * else keeps. Nothing is copied: the same question later reads the records as they are then.
 */
public class ProvenanceComposer {

    private static final String INTENT_RECEIVED = "IntentReceived";
    private static final String REVIEW_REQUESTED = "ReviewRequested";
    private static final String DIAGNOSIS_REQUESTED = "DiagnosisRequested";
    private static final String MODEL_USAGE_RECORDED = "ModelUsageRecorded";
    private static final String PULL_REQUEST_MERGED = "PullRequestMerged";
    /** The type of the artifact that a plan is stored as. */
    private static final String PLAN = "plan";
    private static final int MAX_ACTIONS = 1000;

    private final WorkItemApi workItems;
    private final TaskApi tasks;
    private final RunHistory history;
    private final ChangeDeliveryApi delivery;
    private final ReleaseRecords releases;
    private final RiskAssessmentRepository assessments;
    private final GateRepository gates;
    private final AuditEntryRepository journal;
    private final MergeSampleRepository samples;

    public ProvenanceComposer(
            WorkItemApi workItems,
            TaskApi tasks,
            RunHistory history,
            ChangeDeliveryApi delivery,
            ReleaseRecords releases,
            RiskAssessmentRepository assessments,
            GateRepository gates,
            AuditEntryRepository journal,
            MergeSampleRepository samples) {
        this.workItems = workItems;
        this.tasks = tasks;
        this.history = history;
        this.delivery = delivery;
        this.releases = releases;
        this.assessments = assessments;
        this.gates = gates;
        this.journal = journal;
        this.samples = samples;
    }

    private Provenance.Automatic automatic(WorkItemId id, PullRequestView merge) {
        var grounds = merge.grounds();
        var sample = samples.find(id);
        return new Provenance.Automatic(
                grounds == null ? null : grounds.head(),
                grounds == null ? null : grounds.tier(),
                grounds == null ? null : grounds.policyVersion(),
                grounds == null ? List.of() : grounds.checks(),
                sample.map(drawn -> drawn.state().name()).orElse(null),
                sample.map(MergeSample::decidedBy).orElse(null),
                sample.map(MergeSample::decidedAt).orElse(null));
    }

    /** Empty if there is no such work item. */
    public Optional<Provenance> of(WorkItemId id) {
        return workItems.find(id).map(workItem -> provenance(id, workItem));
    }

    private Provenance provenance(WorkItemId id, WorkItemView workItem) {
        var entries = journal.ofWorkItem(id);
        var hasJournal = entries.stream().anyMatch(entry -> INTENT_RECEIVED.equals(entry.entry().type())
                || REVIEW_REQUESTED.equals(entry.entry().type())
                || DIAGNOSIS_REQUESTED.equals(entry.entry().type()));
        var hashes = hashes(entries);
        var missing = new ArrayList<Provenance.Missing>();
        if (!hasJournal) {
            missing.add(new Provenance.Missing(
                    "JOURNAL",
                    "The work item started before the audit journal: what people did to it and the hashes of its "
                            + "model calls from before are not recorded",
                    null));
        }

        var runs = new ArrayList<Provenance.Run>();
        for (var run : history.of(id)) {
            var calls = new ArrayList<Provenance.ModelCall>();
            for (var call : run.modelCalls()) {
                var hash = hashes.get(call.callId());
                calls.add(new Provenance.ModelCall(
                        call.callId(),
                        call.answeredAt(),
                        call.models(),
                        hash,
                        call.contentStored(),
                        hash != null && !call.contentStored()));
                if (hasJournal && hash == null) {
                    missing.add(new Provenance.Missing(
                            "CONTENT_HASH",
                            "The model call " + call.callId()
                                    + " has no hash: its content was omitted or its attempt was not named",
                            run.runId()));
                }
            }
            var finished = "SUCCEEDED".equals(run.status()) || "DEFECTS_FOUND".equals(run.status());
            if (finished && run.modelCalls().isEmpty()) {
                missing.add(new Provenance.Missing(
                        "MODEL_CALLS", "The run ended and recorded no model call", run.runId()));
            }
            if (finished && run.artifacts().isEmpty()) {
                missing.add(new Provenance.Missing("ARTIFACT", "The run ended and stored no report", run.runId()));
            }
            runs.add(new Provenance.Run(
                    run.runId(),
                    run.stage(),
                    run.agentRole(),
                    run.agentVersion(),
                    run.status(),
                    run.attempts(),
                    run.requestedAt(),
                    calls,
                    run.toolCalls().stream()
                            .map(call -> new Provenance.ToolCall(
                                    call.attempt(),
                                    call.tool(),
                                    call.admittedAt(),
                                    call.decision(),
                                    call.reason(),
                                    call.outcome(),
                                    call.argumentsSha256(),
                                    call.resultSha256()))
                            .toList(),
                    run.artifacts().stream()
                            .map(artifact -> new Provenance.Artifact(
                                    artifact.id(),
                                    artifact.type(),
                                    artifact.version(),
                                    artifact.attempt(),
                                    artifact.sha256(),
                                    artifact.size(),
                                    artifact.createdAt()))
                            .toList(),
                    run.task(),
                    run.resolvesConflict()));
        }

        var assessment = assessments.latest(id);
        // Newest first.
        var allGates = gates.findByWorkItem(id);
        var pullRequest = delivery.find(id);
        var merged = entries.stream()
                .filter(entry -> PULL_REQUEST_MERGED.equals(entry.entry().type()))
                .reduce((first, second) -> second);
        var isMerged = pullRequest.map(view -> view.status() == DeliveryStatus.MERGED).orElse(false);
        var automatic = pullRequest.filter(view -> Boolean.TRUE.equals(view.automatic()));
        // A merge by the factory has no person, which is no link that is missing.
        if (hasJournal && isMerged && automatic.isEmpty()
                && merged.map(entry -> entry.entry().actor() == null).orElse(true)) {
            missing.add(new Provenance.Missing(
                    "MERGED_BY", "The platform did not say who merged the pull request", null));
        }

        return new Provenance(
                id,
                workItem.repository(),
                workItem.project(),
                workItem.description(),
                workItem.requester(),
                requirement(workItem.requirement()),
                workItems.brief(id)
                        .map(brief -> new Provenance.Campaign(
                                brief.campaign(), brief.sha256(), brief.approvedBy(), brief.approvedAt(),
                                brief.fromBrief()))
                        .orElse(null),
                workItem.status().name(),
                runs,
                plan(id, runs),
                assessment
                        .map(a -> new Provenance.Risk(
                                a.tier().level(),
                                a.policyVersion() == null ? null : a.policyVersion().toString(),
                                runs.stream().anyMatch(run -> run.runId().equals(a.runId())) ? a.runId() : null,
                                a.assessedAt()))
                        .orElse(null),
                new Provenance.Approval(approval(assessment.orElse(null), allGates)),
                allGates.stream()
                        .sorted(Comparator.comparing(Gate::openedAt))
                        .map(ProvenanceComposer::gate)
                        .toList(),
                entries.stream()
                        .filter(entry -> entry.entry().actor() != null)
                        .limit(MAX_ACTIONS)
                        .map(ProvenanceComposer::action)
                        .toList(),
                pullRequest
                        .map(view -> new Provenance.Delivery(
                                view.status().name(),
                                view.number(),
                                view.url(),
                                view.branch(),
                                view.mergeCommit(),
                                merged.map(entry -> entry.entry().actor()).orElse(null),
                                merged.map(entry -> entry.entry().actorSource())
                                        .map(Enum::name)
                                        .orElse(null),
                                automatic.map(merge -> automatic(id, merge)).orElse(null)))
                        .orElse(null),
                release(id, workItem.project(), isMerged),
                missing,
                workItem.issue() == null
                        ? null
                        : new Provenance.Issue(
                                workItem.issue().url(),
                                workItem.issue().number(),
                                workItem.issue().account(),
                                workItem.issue().labelledAt()));
    }

    /**
     * Null for a project without releases, and for work that was not merged and is in none. Merged work that waits for
     * its release says so: nothing is missing.
     */
    private Provenance.Release release(WorkItemId id, String project, boolean merged) {
        var found = releases.of(project, id).orElse(null);
        if (found != null) {
            return new Provenance.Release(
                    found.state(), found.number(), found.version(), found.digest(),
                    found.decisions().stream()
                            .map(decision -> new Provenance.Decision(
                                    decision.role(), decision.person(), decision.approved(), decision.decidedAt(),
                                    decision.signed()))
                            .toList(),
                    found.deployments().stream()
                            .map(one -> new Provenance.Deployment(one.environment(), one.at(), one.reportedBy()))
                            .toList());
        }
        return merged && releases.releases(project)
                ? new Provenance.Release("NOT_RELEASED", null, null, null, List.of(), List.of())
                : null;
    }

    private static Provenance.Requirement requirement(WorkItemView.Requirement requirement) {
        return requirement == null
                ? null
                : new Provenance.Requirement(
                        requirement.number(),
                        requirement.version(),
                        requirement.slice(),
                        requirement.criteria(),
                        requirement.iteration());
    }

    /** Null if the work has no tasks. The run of the plan is the last one that wrote one: only that was carried out. */
    private Provenance.Plan plan(WorkItemId id, List<Provenance.Run> runs) {
        var planned = tasks.tasks(id);
        if (planned.isEmpty()) {
            return null;
        }
        var planner = runs.stream()
                .filter(run -> run.artifacts().stream().anyMatch(artifact -> PLAN.equals(artifact.type())))
                .reduce((_, later) -> later)
                .map(Provenance.Run::runId)
                .orElse(null);
        return new Provenance.Plan(
                planner,
                planned.stream()
                        .map(task -> new Provenance.Task(
                                task.id(), task.title(), task.state().name(), task.runs()))
                        .toList());
    }

    /** The hash of each model call, from the entries of {@code ModelUsageRecorded}; calls without one are left out. */
    private static Map<UUID, String> hashes(List<StoredAuditEntry> entries) {
        var hashes = new HashMap<UUID, String>();
        for (var stored : entries) {
            var entry = stored.entry();
            if (MODEL_USAGE_RECORDED.equals(entry.type())) {
                var call = entry.detail().get("callId");
                var hash = entry.detail().get("contentSha256");
                if (call != null && hash != null) {
                    hashes.put(UUID.fromString(call), hash);
                }
            }
        }
        return hashes;
    }

    /** The approval of a specification says nothing about the change that follows it. */
    private static String approval(RiskAssessment assessment, List<Gate> allNewestFirst) {
        var ofSpecification = assessment != null
                && allNewestFirst.stream()
                        .anyMatch(gate -> gate.subject() == GateSubject.SPECIFICATION
                                && gate.runId().equals(assessment.runId()));
        if (assessment == null || ofSpecification) {
            return "NONE_YET";
        }
        var newestFirst = allNewestFirst.stream()
                .filter(gate -> gate.subject() == GateSubject.CHANGE)
                .toList();
        if (newestFirst.isEmpty()) {
            return "NOT_NEEDED";
        }
        return switch (newestFirst.getFirst().status()) {
            case OPEN -> "PENDING";
            case APPROVED -> "APPROVED";
            case CHANGES_REQUESTED -> "CHANGES_REQUESTED";
            case WITHDRAWN -> "WITHDRAWN";
        };
    }

    private static Provenance.Gate gate(Gate gate) {
        return new Provenance.Gate(
                gate.id(),
                gate.stage(),
                gate.subject().name(),
                gate.tier().level(),
                List.copyOf(gate.requiredRoles()),
                gate.status().name(),
                gate.openedAt(),
                gate.decisions().stream()
                        .map(decision -> new Provenance.Decision(
                                decision.role(), decision.approver(), decision.approved(), decision.decidedAt(),
                                decision.signed()))
                        .toList());
    }

    private static Provenance.Action action(StoredAuditEntry stored) {
        var entry = stored.entry();
        return new Provenance.Action(
                stored.seq(),
                entry.recordedAt(),
                entry.type(),
                entry.actor(),
                entry.actorSource() == null ? null : entry.actorSource().name(),
                entry.runId(),
                entry.detail());
    }
}
