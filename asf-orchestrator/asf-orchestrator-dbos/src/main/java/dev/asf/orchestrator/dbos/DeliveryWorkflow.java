package dev.asf.orchestrator.dbos;

import dev.asf.operations.api.IncidentAnalyses;
import dev.asf.orchestrator.core.domain.model.ProductionIncident;
import dev.asf.agentexecution.api.Plan;
import dev.asf.orchestrator.core.domain.model.TaskAssignment;
import dev.asf.workmanagement.api.BriefView;
import dev.asf.workmanagement.api.TaskApi;
import dev.asf.workmanagement.api.TaskView;
import dev.asf.workmanagement.api.TaskWork;
import java.util.function.Function;
import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.api.DiagnosisView;
import dev.asf.changedelivery.api.ReviewView;
import dev.asf.orchestrator.core.domain.model.BrokenBuild;
import dev.asf.governance.api.GateApi;
import dev.asf.orchestrator.core.application.chooseaction.ChooseActionQuery;
import dev.asf.orchestrator.core.application.composeinstructions.ComposeInstructionsQuery;
import dev.asf.orchestrator.core.domain.model.Action;
import dev.asf.orchestrator.core.domain.model.Clarification;
import dev.asf.orchestrator.core.domain.model.IntentSpecification;
import dev.asf.orchestrator.core.domain.model.ReviewedPullRequest;
import dev.asf.orchestrator.core.domain.model.Trigger;
import dev.asf.quality.api.Criteria;
import dev.asf.quality.api.VerificationApi;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.observability.Spans;
import dev.asf.platform.observability.Telemetry;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import dev.dbos.transact.DBOS;
import dev.dbos.transact.workflow.StepOptions;
import dev.dbos.transact.workflow.Workflow;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/**
 * Moves a work item forward by one transition. The workflow ends as soon as it has to wait, for example
 * for an agent run; the event that ends the wait starts the next one. No workflow is kept in memory while
 * waiting, and a new release never has to finish long-running workflows of an older one.
 */
public class DeliveryWorkflow {

    private final DBOS dbos;
    private final QueryBus queries;
    private final WorkItemApi workItems;
    private final RunApi runs;
    private final Workflows workflows;
    private final GateApi gates;
    private final ChangeDeliveryApi changeDelivery;
    private final VerificationApi verifications;
    private final StageResults stageResults;
    private final TaskApi tasks;
    private final Spans spans;
    private final IncidentAnalyses incidents;

    public DeliveryWorkflow(
            DBOS dbos,
            QueryBus queries,
            WorkItemApi workItems,
            RunApi runs,
            Workflows workflows,
            GateApi gates,
            ChangeDeliveryApi changeDelivery,
            VerificationApi verifications,
            StageResults stageResults,
            TaskApi tasks) {
        this(dbos, queries, workItems, runs, workflows, gates, changeDelivery, verifications, stageResults, tasks,
                Spans.none());
    }

    public DeliveryWorkflow(
            DBOS dbos,
            QueryBus queries,
            WorkItemApi workItems,
            RunApi runs,
            Workflows workflows,
            GateApi gates,
            ChangeDeliveryApi changeDelivery,
            VerificationApi verifications,
            StageResults stageResults,
            TaskApi tasks,
            Spans spans) {
        this(dbos, queries, workItems, runs, workflows, gates, changeDelivery, verifications, stageResults, tasks,
                spans, _ -> Optional.empty());
    }

    public DeliveryWorkflow(
            DBOS dbos,
            QueryBus queries,
            WorkItemApi workItems,
            RunApi runs,
            Workflows workflows,
            GateApi gates,
            ChangeDeliveryApi changeDelivery,
            VerificationApi verifications,
            StageResults stageResults,
            TaskApi tasks,
            Spans spans,
            IncidentAnalyses incidents) {
        this.incidents = incidents;
        this.tasks = tasks;
        this.stageResults = stageResults;
        this.spans = spans;
        this.dbos = dbos;
        this.queries = queries;
        this.workItems = workItems;
        this.runs = runs;
        this.workflows = workflows;
        this.gates = gates;
        this.changeDelivery = changeDelivery;
        this.verifications = verifications;
    }

    /** {@code eventId} also identifies the run this transition starts, so a repeated step cannot start two. */
    @Workflow(name = "started")
    public void started(String eventId, String workItemId) {
        transition("started", workItemId, () -> {
            var id = WorkItemId.parse(workItemId);
            boolean fromBrief = dbos.runStep(
                    () -> workItems.brief(id).map(BriefView::fromBrief).orElse(false), options("readBrief"));
            perform(new Trigger.Started(fromBrief), runId(eventId), null, workItemId);
        });
    }

    /**
     * The change is assessed after every stage, also one without a gate, so that its tier is known. In a step of
     * its own: a repeated workflow decides with the same tier and roles.
     */
    @Workflow(name = "stageSucceeded")
    public void stageSucceeded(String eventId, String workItemId, String stage, String runId) {
        transition("stageSucceeded", workItemId, () -> {
            var id = WorkItemId.parse(workItemId);
            var run = runId(runId);
            assess(id, run, stage).ifPresent(assessment -> perform(
                    new Trigger.StageSucceeded(stage, assessment.tier(), assessment.requiredRoles()),
                    runId(eventId),
                    run,
                    workItemId));
        });
    }

    @Workflow(name = "stageFailed")
    public void stageFailed(String eventId, String workItemId, String stage, String reason, String runId) {
        transition("stageFailed", workItemId, () -> {
            perform(new Trigger.StageFailed(stage, reason), runId(eventId), runId(runId), workItemId);
        });
    }

    /** The review is on the pull request: the work is done. */
    @Workflow(name = "reviewPosted")
    public void reviewPosted(String eventId, String workItemId, String runId) {
        transition("reviewPosted", workItemId, () -> {
            step("complete", () -> workItems.complete(
                    WorkItemId.parse(workItemId), runId == null ? null : runId(runId)));
        });
    }

    /**
     * The count of rounds is read in a step of its own: a repeated workflow then decides with the count from
     * before its own {@code rework}.
     */
    @Workflow(name = "defectsFound")
    public void defectsFound(String eventId, String workItemId, String stage, String findings, String runId) {
        transition("defectsFound", workItemId, () -> {
            var id = WorkItemId.parse(workItemId);
            var run = runId(runId);
            // In a review, findings are the result and the work goes on: the change needs its tier as after a
            // success.
            if (findWorkflow(id).result() == CompiledWorkflow.Result.REVIEW
                    && assess(id, run, stage).isEmpty()) {
                return;
            }
            int roundsUsed = dbos.runStep(
                    () -> workItems.find(id).orElseThrow().reworkRounds(), options("countReworkRounds"));
            perform(new Trigger.DefectsFound(stage, findings, roundsUsed), runId(eventId), run, workItemId);
        });
    }

    /**
     * The exit criteria of {@code stage} were checked, for the run {@code runId}. The tier is assessed again, as
     * the gate that may follow needs it; the assessment of a run never changes.
     */
    @Workflow(name = "stageVerified")
    public void stageVerified(
            String eventId, String workItemId, String stage, String runId, String verdict, String text) {
        transition("stageVerified", workItemId, () -> {
            var id = WorkItemId.parse(workItemId);
            var run = runId(runId);
            var assessment = assess(id, run, stage);
            if (assessment.isEmpty()) {
                return;
            }
            int roundsUsed = dbos.runStep(
                    () -> workItems.find(id).orElseThrow().reworkRounds(), options("countReworkRounds"));
            perform(
                    new Trigger.StageVerified(
                            stage,
                            Trigger.Verdict.valueOf(verdict),
                            assessment.get().tier(),
                            assessment.get().requiredRoles(),
                            text,
                            roundsUsed),
                    runId(eventId), run, workItemId);
        });
    }

    /** The work item already waits for {@code runId}, which the event of the person's action names. */
    @Workflow(name = "stageRequested")
    public void stageRequested(String eventId, String workItemId, String stage, String runId) {
        transition("stageRequested", workItemId, () -> {
            perform(new Trigger.StageRequested(stage), runId(runId), runId(runId), workItemId);
        });
    }

    /**
     * The gate after {@code stage} is decided. {@code runId} is the run that the work item still waits for;
     * {@code comment} is what a person asked to change, and null for an approval.
     */
    @Workflow(name = "gateDecided")
    public void gateDecided(
            String eventId, String workItemId, String stage, String runId, boolean approved, String comment) {
        transition("gateDecided", workItemId, () -> {
            perform(new Trigger.GateDecided(stage, approved), runId(eventId), runId(runId), workItemId, comment);
        });
    }

    /**
     * The run {@code runId} did the task {@code task} of a plan: its changes are to be merged. This and the other workflows
     * of tasks record the outcome and request what follows from it in one step. Repeating it records nothing again and
     * requests the same.
     */
    @Workflow(name = "taskSucceeded")
    public void taskSucceeded(String eventId, String workItemId, String stage, String task, String runId) {
        task("taskSucceeded", workItemId, stage, id -> tasks.succeeded(id, task, runId(runId)));
    }

    /** The run {@code runId} or the merge {@code mergeId} of a task failed; the other one of the two is null. */
    @Workflow(name = "taskFailed")
    public void taskFailed(
            String eventId, String workItemId, String stage, String task, String runId, String mergeId, String reason) {
        task("taskFailed", workItemId, stage, id -> runId == null
                ? tasks.mergeFailed(id, task, UUID.fromString(mergeId), reason)
                : tasks.failed(id, task, runId(runId), reason));
    }

    @Workflow(name = "taskMerged")
    public void taskMerged(String eventId, String workItemId, String stage, String task, String mergeId) {
        task("taskMerged", workItemId, stage, id -> tasks.merged(id, task, UUID.fromString(mergeId)));
    }

    /** The changes of the task conflict in {@code files} with those merged before: an agent resolves it. */
    @Workflow(name = "taskConflicted")
    public void taskConflicted(
            String eventId, String workItemId, String stage, String task, String mergeId, String[] files) {
        task("taskConflicted", workItemId, stage,
                id -> tasks.conflicted(id, task, UUID.fromString(mergeId), List.of(files)));
    }

    private void task(String name, String workItemId, String stageId, Function<WorkItemId, TaskWork> outcome) {
        transition(name, workItemId, () -> {
            var id = WorkItemId.parse(workItemId);
            var stage = findWorkflow(id).stages().stream()
                    .filter(candidate -> candidate.id().equals(stageId))
                    .findFirst()
                    .orElseThrow();
            step("recordTask", () -> request(id, stage, outcome.apply(id)));
        });
    }

    @Workflow(name = "cancelled")
    public void cancelled(String eventId, String workItemId) {
        transition("cancelled", workItemId, () -> {
            var id = WorkItemId.parse(workItemId);
            step("cancelRuns", () -> runs.cancel(id));
            step("withdrawGates", () -> gates.withdraw(id));
            step("withdrawChangeSet", () -> changeDelivery.withdraw(id));
            step("withdrawVerifications", () -> verifications.withdraw(id));
        });
    }

    /**
     * The pull request of the work item is open, or its change was empty. {@code runId} is the run that the work
     * item has waited for since the last stage.
     */
    @Workflow(name = "delivered")
    public void delivered(String eventId, String workItemId, String runId, boolean pullRequest) {
        transition("delivered", workItemId, () -> {
            var id = WorkItemId.parse(workItemId);
            if (pullRequest) {
                // People review it from here on; the merge or the closing ends the work.
                step("inReview", () -> workItems.inReview(id, runId(runId)));
            } else {
                step("complete", () -> workItems.complete(id, runId(runId)));
            }
        });
    }

    /**
     * The pull request sent feedback back. {@code runId} is the delivered run that the work item waits for, so
     * that a late or repeated event changes nothing. {@code kind} is the strongest kind of the feedback.
     */
    @Workflow(name = "feedbackReceived")
    public void feedbackReceived(
            String eventId,
            String workItemId,
            String runId,
            String kind,
            String text,
            boolean countsAsRound) {
        transition("feedbackReceived", workItemId, () -> {
            var id = WorkItemId.parse(workItemId);
            var after = runId(runId);
            var feedbackKind = WorkItemView.Clarification.Kind.valueOf(kind);
            // As for defects: read in a step, so that a repeated workflow decides with the count from before.
            int roundsUsed = dbos.runStep(
                    () -> workItems.find(id).orElseThrow().reworkRounds(), options("countReworkRounds"));
            var workflow = findWorkflow(id);
            DomainQueryResponse<Action> response =
                    queries.push(new ChooseActionQuery(workflow, new Trigger.FeedbackReceived(countsAsRound, roundsUsed, text)));
            switch (response.getResponse()) {
                case Action.Revise(var stage, var counts) -> {
                    boolean mayRequest = dbos.runStep(
                            () -> workItems.revise(id, stage.id(), runId(eventId), after, feedbackKind, text, counts),
                            options("revise"));
                    if (mayRequest) {
                        begin(id, stage, runId(eventId));
                    }
                }
                case Action.Block(var reason, var roundsUsedBy) -> step(
                        "blockInReview",
                        () -> workItems.blockInReview(
                                id,
                                after,
                                workflow.feedbackStage().id(),
                                "The checks of the pull request still fail after the rework rounds:\n\n" + reason,
                                feedbackKind,
                                text,
                                roundsUsedBy));
                default -> throw new IllegalStateException("Unexpected action " + response.getResponse());
            }
        });
    }

    /** People merged the pull request: the work is done, whatever it was doing. */
    @Workflow(name = "pullRequestMerged")
    public void pullRequestMerged(String eventId, String workItemId) {
        transition("pullRequestMerged", workItemId, () -> {
            var id = WorkItemId.parse(workItemId);
            step("merged", () -> workItems.merged(id));
            step("cancelRuns", () -> runs.cancel(id));
            step("withdrawGates", () -> gates.withdraw(id));
            step("withdrawVerifications", () -> verifications.withdraw(id));
        });
    }

    /** People closed the pull request without merging it. The cancel that this records runs {@code cancelled}. */
    @Workflow(name = "pullRequestClosed")
    public void pullRequestClosed(String eventId, String workItemId) {
        transition("pullRequestClosed", workItemId, () -> {
            step("closed", () -> workItems.closed(WorkItemId.parse(workItemId), "pull request closed"));
        });
    }

    /** Delivery failed in a way that repeating it cannot fix. */
    @Workflow(name = "deliveryFailed")
    public void deliveryFailed(String eventId, String workItemId, String runId, String reason) {
        transition("deliveryFailed", workItemId, () -> {
            step("block", () -> workItems.block(WorkItemId.parse(workItemId), runId(runId), reason, List.of()));
        });
    }

    /** A short trace of its own: a transition is not part of the run that led to it. */
    private void transition(String name, String workItemId, Runnable body) {
        try (var span = spans.open(Telemetry.TRANSITION_SPAN + " " + name)) {
            span.set(Telemetry.WORK_ITEM_ID, workItemId);
            try {
                body.run();
            } catch (RuntimeException e) {
                span.fail(e);
                throw e;
            }
        }
    }

    /**
     * {@code newRun} is the run that a started stage gets, and {@code run} the one whose outcome led here, or
     * null for the first stage.
     */
    private void perform(Trigger trigger, RunId newRun, RunId run, String workItemId) {
        perform(trigger, newRun, run, workItemId, null);
    }

    private void perform(Trigger trigger, RunId newRun, RunId run, String workItemId, String comment) {
        var id = WorkItemId.parse(workItemId);
        var workflow = findWorkflow(id);
        DomainQueryResponse<Action> response = queries.push(new ChooseActionQuery(workflow, trigger));
        switch (response.getResponse()) {
            case Action.StartStage(var stage) -> {
                boolean mayRequest = dbos.runStep(
                        () -> workItems.enterStage(id, stage.id(), newRun, run), options("enterStage"));
                if (mayRequest) {
                    begin(id, stage, newRun);
                }
            }
            case Action.Rework(var stage) -> {
                boolean mayRequest = dbos.runStep(
                        () -> workItems.rework(id, stage.id(), newRun, run), options("rework"));
                if (mayRequest) {
                    begin(id, stage, newRun);
                }
            }
            case Action.OpenGate(var stage, var roles) -> {
                boolean mayOpen = dbos.runStep(() -> workItems.awaitApproval(id, run), options("awaitApproval"));
                if (mayOpen) {
                    // The event ID, which also names the new run of other transitions.
                    step("openGate", () -> openGate(newRun.value(), id, stage.id(), run, roles));
                }
            }
            case Action.VerifyStage(var stage) -> step("requestVerification", () -> requestVerification(id, stage, newRun, run));
            case Action.ReturnForChanges(var stage) -> {
                boolean mayRequest = dbos.runStep(
                        () -> workItems.requestChanges(id, stage.id(), newRun, run, comment),
                        options("requestChanges"));
                if (mayRequest) {
                    begin(id, stage, newRun);
                }
            }
            case Action.Revise _ -> throw new IllegalStateException("Feedback is handled by feedbackReceived");
            case Action.Complete _ -> {
                // Read in a step: a repeated workflow decides the same, whatever the configuration says by then.
                var repository = workItems.find(id).orElseThrow().repository();
                boolean delivers = dbos.runStep(() -> changeDelivery.delivers(repository), options("findDelivery"));
                if (delivers) {
                    step("awaitDelivery", () -> workItems.awaitDelivery(id, run));
                } else {
                    step("complete", () -> workItems.complete(id, run));
                }
            }
            // Whatever the repository is configured for: a review is never pushed, only posted.
            case Action.PostReview _ -> step("awaitDelivery", () -> workItems.awaitDelivery(id, run));
            case Action.Block(var reason, var roundsUsedBy) ->
                step("block", () -> workItems.block(id, run, reason, roundsUsedBy));
        }
    }

    /**
     * What the policy says about the change that {@code run} left. Empty if no decision can be obtained: then the
     * work item is blocked with the reason, and nothing may follow. A retry runs the stage again.
     */
    private Optional<GateApi.Assessment> assess(WorkItemId id, RunId run, String stage) {
        try {
            return Optional.of(dbos.runStep(() -> decision(id, run), options("assessRisk")));
        } catch (NoDecisionException e) {
            step("block", () -> workItems.block(
                    id,
                    run,
                    "The policy gave no decision about the change after stage '%s', so it goes no further: %s"
                            .formatted(stage, e.getMessage()),
                    List.of()));
            return Optional.empty();
        }
    }

    /** With an exception of its own, so that a failure of the engine is never taken for one of the policy. */
    private GateApi.Assessment decision(WorkItemId id, RunId run) {
        try {
            return gates.assess(id, run);
        } catch (RuntimeException e) {
            throw new NoDecisionException(e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }

    /** A step, so that a short database failure is retried and a repeated workflow decides the same. */
    private CompiledWorkflow findWorkflow(WorkItemId id) {
        return dbos.runStep(
                () -> workflows.find(workItems.find(id).orElseThrow().workflow()).orElseThrow(),
                options("findWorkflow"));
    }

    /** What the agent of {@code role} is told of the pull request: its own earlier findings, not the others'. */
    private static ReviewedPullRequest reviewed(ReviewView review, String role) {
        return new ReviewedPullRequest(
                review.title(),
                review.description(),
                review.earlier().stream()
                        .filter(finding -> finding.agentRole().equals(role))
                        .map(f -> new ReviewedPullRequest.EarlierFinding(
                                f.id(), f.severity(), f.category(), f.path(), f.line(), f.problem()))
                        .toList());
    }

    /**
     * The latest version, or null if none was written. For a stage after that of the specification it is the approved
     * one: only that stage writes one, and its gate comes before anything else.
     */
    private IntentSpecification specification(WorkItemId id, CompiledWorkflow.Stage stage) {
        var versions = stageResults.specifications(id);
        if (versions.isEmpty()) {
            return null;
        }
        var latest = versions.getLast();
        return new IntentSpecification(
                !stage.id().equals(latest.stage()),
                latest.summary(),
                latest.criteria().stream()
                        .map(criterion -> new IntentSpecification.Criterion(criterion.id(), criterion.text()))
                        .toList(),
                latest.assumptions(),
                latest.outOfScope(),
                latest.designNotes());
    }

    private static Clarification.Kind kind(WorkItemView.Clarification.Kind kind) {
        return Clarification.Kind.valueOf(kind.name());
    }

    /**
     * The work of a stage that the work item has just entered with {@code run}. A stage with tasks works on those until
     * all are done; from then on it is like any other, with one agent for the whole change.
     */
    private void begin(WorkItemId id, CompiledWorkflow.Stage stage, RunId run) {
        if (stage.tasks() != null) {
            boolean runsTasks = dbos.runStep(() -> tasks.runsTasks(id, run), options("findTasks"));
            if (runsTasks) {
                step("startTasks", () -> request(id, stage, enterTasks(id, stage, run)));
                return;
            }
        }
        step("requestRun", () -> requestRun(id, stage, run));
    }

    private TaskWork enterTasks(WorkItemId id, CompiledWorkflow.Stage stage, RunId run) {
        var plan = plan(id);
        return tasks.enter(
                id,
                stage.id(),
                run,
                stage.tasks().maxParallel(),
                new TaskApi.NewPlan(
                        plan.runId(),
                        plan.tasks().stream()
                                .map(task -> new TaskApi.NewTask(
                                        task.id(), task.title(), task.dependsOn(), task.criteria()))
                                .toList()));
    }

    private Plan plan(WorkItemId id) {
        return stageResults.plan(id)
                .orElseThrow(() -> new IllegalStateException("Work item " + id + " has no plan"));
    }

    /** Requests every run of {@code work}, and its merge, also those that were requested before. */
    private void request(WorkItemId id, CompiledWorkflow.Stage stage, TaskWork work) {
        var workItem = workItems.find(id).orElseThrow();
        if (!work.runs().isEmpty()) {
            var plan = plan(id);
            var specification = specification(id, stage);
            var views = tasks.tasks(id);
            for (var run : work.runs()) {
                var instructions = instructions(
                        id, workItem, stage, specification, assignment(run, plan, specification, views));
                runs.request(
                        run.runId(),
                        new AgentTask(
                                id, stage.id(), stage.agentRole(), workItem.repository(), instructions, null,
                                run.task(), run.resolves()));
            }
        }
        if (work.merge() != null) {
            var merge = work.merge();
            runs.requestMerge(
                    merge.mergeId(), id, stage.id(), merge.task(), merge.runId(), workItem.repository());
        }
        // As for a single run, and also if nothing was requested: a repeat finds nothing to do in cancelled work, but
        // the attempt before it may have requested some of its runs.
        if (ended(workItems.find(id).orElseThrow().status())) {
            runs.cancel(id);
        }
    }

    private static TaskAssignment assignment(
            TaskWork.Run run, Plan plan, IntentSpecification specification, List<TaskView> views) {
        var task = plan.tasks().stream()
                .filter(candidate -> candidate.id().equals(run.task()))
                .findFirst()
                .orElseThrow();
        var others = views.stream()
                .filter(view -> !view.id().equals(run.task()))
                .map(view -> new TaskAssignment.Other(view.id(), view.title(), place(view.state())))
                .toList();
        var included = views.stream()
                .filter(view -> view.id().equals(run.task()))
                .flatMap(view -> view.included().stream())
                .toList();
        return new TaskAssignment(
                task.id(),
                task.title(),
                task.description(),
                specification == null
                        ? List.of()
                        : specification.criteria().stream()
                                .filter(criterion -> task.criteria().contains(criterion.id()))
                                .toList(),
                task.areas(),
                others,
                run.files(),
                run.resolves() == null
                        ? List.of()
                        : others.stream()
                                .filter(other -> other.place() == TaskAssignment.Place.IN_SANDBOX)
                                .filter(other -> !included.contains(other.id()))
                                .toList());
    }

    private static TaskAssignment.Place place(TaskView.State state) {
        return switch (state) {
            case DONE -> TaskAssignment.Place.IN_SANDBOX;
            case RUNNING, MERGING -> TaskAssignment.Place.BEING_DONE;
            case WAITING, BLOCKED -> TaskAssignment.Place.LATER;
        };
    }

    private String instructions(
            WorkItemId id,
            WorkItemView workItem,
            CompiledWorkflow.Stage stage,
            IntentSpecification specification,
            TaskAssignment task) {
        DomainQueryResponse<String> instructions = queries.push(new ComposeInstructionsQuery(
                workItem.description(),
                workItem.clarifications().stream()
                        .map(c -> new Clarification(c.question(), c.answer(), kind(c.kind())))
                        .toList(),
                changeDelivery.review(id).map(review -> reviewed(review, stage.agentRole())).orElse(null),
                specification,
                task,
                changeDelivery.diagnosis(id).map(DeliveryWorkflow::broken).orElse(null),
                incidents.brief(id).map(DeliveryWorkflow::incident).orElse(null)));
        return instructions.getResponse();
    }

    private static ProductionIncident incident(IncidentAnalyses.Brief brief) {
        return new ProductionIncident(
                brief.alerts().stream()
                        .map(a -> new ProductionIncident.Alert(
                                a.labels(), a.annotations(), a.startsAt(), a.resolved()))
                        .toList(),
                brief.signals(),
                brief.deployments().stream()
                        .map(d -> new ProductionIncident.Deployment(
                                d.commit(),
                                d.deployedAt(),
                                d.workItems().stream().map(item -> item.value().toString()).toList(),
                                d.commits().stream()
                                        .map(c -> new ProductionIncident.Commit(c.sha(), c.subject()))
                                        .toList()))
                        .toList());
    }

    private static BrokenBuild broken(DiagnosisView view) {
        return new BrokenBuild(
                view.commit(),
                view.number() != null,
                view.repeated(),
                view.checks().stream()
                        .map(c -> new BrokenBuild.Check(c.name(), c.summary(), c.log()))
                        .toList(),
                view.otherChecks(),
                view.commits().stream()
                        .map(c -> new BrokenBuild.Commit(c.sha(), c.subject(), c.author()))
                        .toList(),
                view.title(),
                view.description());
    }

    private void requestRun(WorkItemId id, CompiledWorkflow.Stage stage, RunId runId) {
        var workItem = workItems.find(id).orElseThrow();
        runs.request(
                runId,
                new AgentTask(
                        id, stage.id(), stage.agentRole(), workItem.repository(),
                        instructions(id, workItem, stage, specification(id, stage), null)));
        // A cancel or a merge may have come in between. Read again: whichever comes last sees the other.
        if (ended(workItems.find(id).orElseThrow().status())) {
            runs.cancel(id);
        }
    }

    /** The event ID, which names the new run of other transitions, names the verification. */
    private void requestVerification(WorkItemId id, CompiledWorkflow.Stage stage, RunId newRun, RunId run) {
        var exit = stage.exit();
        verifications.request(
                newRun.value(), id, run, stage.id(),
                new Criteria(Set.copyOf(exit.checks()), exit.failOn(), exit.minCoverage()));
        // As for a run: a cancel or a merge may have come in between.
        if (ended(workItems.find(id).orElseThrow().status())) {
            verifications.withdraw(id);
        }
    }

    private void openGate(UUID gateId, WorkItemId id, String stage, RunId run, List<String> roles) {
        gates.open(gateId, id, stage, run, roles);
        // As for a run: a cancel or a merge may have come in between.
        if (ended(workItems.find(id).orElseThrow().status())) {
            gates.withdraw(id);
        }
    }

    private static boolean ended(WorkItemStatus status) {
        return status == WorkItemStatus.CANCELLED || status == WorkItemStatus.DONE;
    }

    private void step(String name, Runnable body) {
        dbos.runStep(body::run, options(name));
    }

    private static StepOptions options(String name) {
        return new StepOptions(name).withMaxAttempts(5);
    }

    private static RunId runId(String id) {
        return new RunId(UUID.fromString(id));
    }
}
