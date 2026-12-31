package dev.asf.orchestrator.dbos;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.junit.jupiter.api.Assertions.assertEquals;
import dev.asf.agentexecution.api.Plan;
import dev.asf.workmanagement.api.BriefView;
import dev.asf.workmanagement.api.TaskApi;
import dev.asf.workmanagement.api.TaskView;
import dev.asf.workmanagement.api.TaskWork;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.agentexecution.api.Specification;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.governance.api.GateApi;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.Severity;
import dev.asf.projectworkflow.api.CompiledWorkflow.Exit;
import dev.asf.quality.api.Criteria;
import dev.asf.quality.api.VerificationApi;
import java.time.Instant;
import java.util.Set;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.orchestrator.core.application.chooseaction.ChooseActionQueryHandler;
import dev.asf.orchestrator.core.application.composeinstructions.ComposeInstructionsQueryHandler;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.CompiledWorkflow.Gate;
import dev.asf.projectworkflow.api.CompiledWorkflow.Rework;
import dev.asf.projectworkflow.api.CompiledWorkflow.Stage;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import dev.dbos.transact.DBOS;
import dev.dbos.transact.execution.ThrowingRunnable;
import dev.dbos.transact.execution.ThrowingSupplier;
import dev.dbos.transact.workflow.StepOptions;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.albertsanso.commons.query.SynchronousQueryBus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatcher;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DeliveryWorkflowTest {

    private static final WorkItemId ID = new WorkItemId(new UUID(0, 1));
    private static final UUID EVENT = new UUID(0, 2);
    private static final RunId RUN = new RunId(EVENT);
    private static final RunId TESTED = new RunId(new UUID(0, 3));

    private static final CompiledWorkflow SIMPLE = new CompiledWorkflow(
            "simple",
            "1.0.0",
            List.of(new Stage("implement", "coder"), new Stage("test", "tester", new Rework("implement", 3))));

    private final DBOS dbos = mock(DBOS.class);
    private final WorkItemApi workItems = mock(WorkItemApi.class);
    private final RunApi runs = mock(RunApi.class);
    private final Workflows workflows = mock(Workflows.class);
    private final GateApi gates = mock(GateApi.class);
    private final ChangeDeliveryApi changeDelivery = mock(ChangeDeliveryApi.class);
    private final VerificationApi verifications = mock(VerificationApi.class);
    private final StageResults stageResults = mock(StageResults.class);
    private final TaskApi tasks = mock(TaskApi.class);
    private final DeliveryWorkflow delivery = new DeliveryWorkflow(
            dbos,
            new SynchronousQueryBus(
                    List.of(new ChooseActionQueryHandler(), new ComposeInstructionsQueryHandler())),
            workItems,
            runs,
            workflows,
            gates,
            changeDelivery,
            verifications,
            stageResults,
            tasks);

    @BeforeEach
    void workflowOfTheWorkItem() {
        when(workflows.find(SIMPLE.ref())).thenReturn(Optional.of(SIMPLE));
        when(gates.assess(any(), any())).thenReturn(assessment(new RiskTier(2)));
    }

    private static GateApi.Assessment assessment(RiskTier tier, String... policyRoles) {
        return new GateApi.Assessment(tier, List.of(policyRoles));
    }

    /** Runs each step at once. */
    @BeforeEach
    void steps() throws Exception {
        when(dbos.runStep(any(ThrowingSupplier.class), any(StepOptions.class)))
                .thenAnswer(call -> call.<ThrowingSupplier<?, ?>>getArgument(0).execute());
        doAnswer(call -> {
                    call.<ThrowingRunnable<?>>getArgument(0).execute();
                    return null;
                })
                .when(dbos)
                .runStep(any(ThrowingRunnable.class), any(StepOptions.class));
    }

    private static final CompiledWorkflow REVIEW = new CompiledWorkflow(
            "review",
            "1.0.0",
            List.of(new Stage("review", "pull-request-reviewer"), new Stage("security", "pull-request-security")),
            CompiledWorkflow.Result.REVIEW);

    private void reviewing(WorkItemStatus status) {
        var item = view(status, 0, REVIEW.ref());
        when(workItems.find(ID)).thenReturn(item);
        when(workflows.find(REVIEW.ref())).thenReturn(Optional.of(REVIEW));
        when(changeDelivery.review(ID)).thenReturn(Optional.empty());
    }

    @Test
    void aRepeatedStartOfAReviewRequestsTheSameRunAgain() {
        reviewing(WorkItemStatus.IN_PROGRESS);
        when(workItems.enterStage(ID, "review", RUN, null)).thenReturn(true);

        delivery.started(EVENT.toString(), ID.toString());
        delivery.started(EVENT.toString(), ID.toString());

        // The run has the ID of the event, so the second request queues nothing.
        verify(runs, times(2)).request(eq(RUN), any());
    }

    @Test
    void findingsOfAReviewAreAssessedForTheirRiskAndLeadToTheNextStage() {
        reviewing(WorkItemStatus.IN_PROGRESS);
        when(workItems.enterStage(ID, "security", RUN, TESTED)).thenReturn(true);

        delivery.defectsFound(EVENT.toString(), ID.toString(), "review", "a bug", TESTED.value().toString());

        verify(gates).assess(ID, TESTED);
        verify(runs).request(eq(RUN), any());
        verify(workItems, never()).rework(any(), any(), any(), any());
        verify(workItems, never()).block(any(), any(), any(), any());
    }

    @Test
    void theEndOfAReviewAwaitsItsPostingWhateverTheRepositoryDeliversAndCreatesNoChange() {
        reviewing(WorkItemStatus.IN_PROGRESS);

        delivery.defectsFound(EVENT.toString(), ID.toString(), "security", "a hole", TESTED.value().toString());
        delivery.defectsFound(EVENT.toString(), ID.toString(), "security", "a hole", TESTED.value().toString());

        verify(workItems, times(2)).awaitDelivery(ID, TESTED);
        verify(changeDelivery, never()).delivers(any());
        verify(workItems, never()).complete(any(), any());
    }

    @Test
    void aPostedReviewCompletesTheWorkItemForTheRunItWaitsFor() {
        delivery.reviewPosted(EVENT.toString(), ID.toString(), TESTED.value().toString());

        verify(workItems).complete(ID, TESTED);
    }

    @Test
    void aPostedCommentOnAFlakyBuildCompletesTheWorkItemWithoutARun() {
        delivery.reviewPosted(EVENT.toString(), ID.toString(), null);
        delivery.reviewPosted(EVENT.toString(), ID.toString(), null);

        verify(workItems, times(2)).complete(ID, null);
    }

    private static final CompiledWorkflow PLANNED = new CompiledWorkflow(
            "planned",
            "1.0.0",
            List.of(
                    new Stage("plan", "planner"),
                    new Stage("implement", "coder", null, null, null, new CompiledWorkflow.Tasks(2)),
                    new Stage("test", "tester", new Rework("implement", 3))),
            CompiledWorkflow.Result.CHANGE,
            "implement");
    private static final RunId FIRST = new RunId(new UUID(1, 1));
    private static final RunId SECOND = new RunId(new UUID(1, 2));
    private static final UUID MERGE = new UUID(1, 3);
    private static final TaskWork TWO_RUNS = new TaskWork(
            List.of(new TaskWork.Run("T1", FIRST, null, List.of()), new TaskWork.Run("T2", SECOND, null, List.of())),
            null);

    private void planned(WorkItemStatus... statuses) {
        var items = java.util.Arrays.stream(statuses).map(status -> view(status, 0, PLANNED.ref())).toList();
        when(workItems.find(ID)).thenReturn(items.getFirst(), items.subList(1, items.size()).toArray(Optional[]::new));
        when(workflows.find(PLANNED.ref())).thenReturn(Optional.of(PLANNED));
        when(stageResults.plan(ID)).thenReturn(Optional.of(new Plan(
                TESTED, "abc", "s",
                List.of(
                        new Plan.Task("T1", "First", "Do one", List.of(), List.of("AC-1"), List.of()),
                        new Plan.Task("T2", "Second", "Do two", List.of(), List.of(), List.of())))));
        when(tasks.tasks(ID)).thenReturn(List.of(
                task("T1", "First", TaskView.State.DONE), task("T2", "Second", TaskView.State.RUNNING)));
    }

    private static TaskView task(String id, String title, TaskView.State state) {
        return new TaskView(id, title, List.of(), List.of(), state, null, List.of(), List.of());
    }

    /** The names of the steps, in their order. */
    private List<String> stepNames() {
        return org.mockito.Mockito.mockingDetails(dbos).getInvocations().stream()
                .filter(call -> call.getMethod().getName().equals("runStep"))
                .map(call -> call.<StepOptions>getArgument(1).name())
                .toList();
    }

    @Test
    void aWorkflowWithoutTasksTakesTheStepsThatItAlwaysTook() {
        var inProgress = view(WorkItemStatus.IN_PROGRESS);
        when(workItems.find(ID)).thenReturn(inProgress);
        when(workItems.enterStage(any(), any(), any(), any())).thenReturn(true);
        when(workItems.rework(any(), any(), any(), any())).thenReturn(true);
        when(workItems.requestChanges(any(), any(), any(), any(), any())).thenReturn(true);
        when(workItems.revise(any(), any(), any(), any(), any(), any(), anyBoolean())).thenReturn(true);
        var event = EVENT.toString();
        var item = ID.toString();
        var run = TESTED.value().toString();

        delivery.started(event, item);
        delivery.stageSucceeded(event, item, "implement", run);
        delivery.stageRequested(event, item, "test", run);
        delivery.defectsFound(event, item, "test", "a bug", run);
        delivery.gateDecided(event, item, "test", run, false, "change it");
        delivery.feedbackReceived(event, item, run, "REVIEW", "text", false);

        assertEquals(
                List.of(
                        "readBrief", "findWorkflow", "enterStage", "requestRun",
                        "assessRisk", "findWorkflow", "enterStage", "requestRun",
                        "findWorkflow", "enterStage", "requestRun",
                        "findWorkflow", "countReworkRounds", "findWorkflow", "rework", "requestRun",
                        "findWorkflow", "requestChanges", "requestRun",
                        "countReworkRounds", "findWorkflow", "revise", "requestRun"),
                stepNames());
        verifyNoInteractions(tasks);
    }

    @Test
    void thePlanStartsItsTasksInPlaceOfARunAndARepeatRequestsTheSame() {
        planned(WorkItemStatus.IN_PROGRESS);
        when(workItems.enterStage(ID, "implement", RUN, TESTED)).thenReturn(true);
        when(tasks.runsTasks(ID, RUN)).thenReturn(true);
        when(tasks.enter(eq(ID), eq("implement"), eq(RUN), eq(2), any())).thenReturn(TWO_RUNS);

        delivery.stageSucceeded(EVENT.toString(), ID.toString(), "plan", TESTED.value().toString());
        delivery.stageSucceeded(EVENT.toString(), ID.toString(), "plan", TESTED.value().toString());

        // Every request names the runs that the plan chose, so the second one queues nothing.
        verify(runs, times(2)).request(eq(FIRST), argThat(task -> task.task().equals("T1")
                && task.stage().equals("implement")
                && task.instructions().contains("Do one")
                && !task.instructions().contains("Do two")));
        verify(runs, times(2)).request(eq(SECOND), argThat(task -> task.task().equals("T2")));
        verify(runs, never()).request(eq(RUN), any());
        verify(tasks, times(2)).enter(eq(ID), eq("implement"), eq(RUN), eq(2), argThat(plan ->
                plan.runId().equals(TESTED) && plan.tasks().size() == 2));
    }

    @Test
    void theOutcomeOfATaskIsRecordedAndWhatFollowsIsRequestedAgainByARepeat() {
        planned(WorkItemStatus.IN_PROGRESS);
        var merge = new TaskWork(List.of(), new TaskWork.Merge(MERGE, "T1", FIRST));
        when(tasks.succeeded(ID, "T1", FIRST)).thenReturn(merge);
        when(tasks.failed(ID, "T1", FIRST, "why")).thenReturn(TWO_RUNS);
        when(tasks.mergeFailed(ID, "T1", MERGE, "why")).thenReturn(TWO_RUNS);
        when(tasks.merged(ID, "T1", MERGE)).thenReturn(TWO_RUNS);
        var event = EVENT.toString();
        var item = ID.toString();
        for (int i = 0; i < 2; i++) {
            delivery.taskSucceeded(event, item, "implement", "T1", FIRST.value().toString());
            delivery.taskFailed(event, item, "implement", "T1", FIRST.value().toString(), null, "why");
            delivery.taskFailed(event, item, "implement", "T1", null, MERGE.toString(), "why");
            delivery.taskMerged(event, item, "implement", "T1", MERGE.toString());
        }

        verify(runs, times(2)).requestMerge(MERGE, ID, "implement", "T1", FIRST, "demo");
        verify(runs, times(6)).request(eq(SECOND), any());
        // Only the end of all tasks concerns the work item.
        verify(workItems, never()).block(any(), any(), any(), any());
        verify(workItems, never()).enterStage(any(), any(), any(), any());
        verifyNoInteractions(gates);
    }

    @Test
    void anAgentGetsAConflictWithBothTasksAndTheFiles() {
        planned(WorkItemStatus.IN_PROGRESS);
        when(tasks.conflicted(ID, "T2", MERGE, List.of("a.txt"))).thenReturn(new TaskWork(
                List.of(new TaskWork.Run("T2", SECOND, MERGE, List.of("a.txt"))), null));

        delivery.taskConflicted(
                EVENT.toString(), ID.toString(), "implement", "T2", MERGE.toString(), new String[] {"a.txt"});

        verify(runs).request(eq(SECOND), argThat(task -> task.merge().equals(MERGE)
                && task.instructions().contains("- a.txt")
                && task.instructions().contains("T2: Second")
                && task.instructions().contains("The tasks on the other side:\n```\n- T1: First\n```")));
    }

    @Test
    void afterAllTasksOneRunWorksOnTheWholeChange() {
        planned(WorkItemStatus.IN_PROGRESS);
        when(tasks.runsTasks(ID, RUN)).thenReturn(false);
        when(workItems.rework(ID, "implement", RUN, TESTED)).thenReturn(true);
        when(workItems.requestChanges(ID, "implement", RUN, TESTED, "change it")).thenReturn(true);
        when(workItems.revise(any(), any(), any(), any(), any(), any(), anyBoolean())).thenReturn(true);
        var run = TESTED.value().toString();

        delivery.defectsFound(EVENT.toString(), ID.toString(), "test", "a bug", run);
        delivery.gateDecided(EVENT.toString(), ID.toString(), "test", run, false, "change it");
        delivery.feedbackReceived(EVENT.toString(), ID.toString(), run, "CHECKS", "red", true);

        verify(runs, times(3)).request(eq(RUN), argThat(task -> task.task() == null && task.merge() == null));
        verify(tasks, never()).enter(any(), any(), any(), anyInt(), any());
    }

    @Test
    void aCancelBetweenTheRequestsOfTwoTasksStopsBoth() {
        planned(WorkItemStatus.IN_PROGRESS, WorkItemStatus.IN_PROGRESS, WorkItemStatus.CANCELLED);
        when(tasks.merged(ID, "T1", MERGE)).thenReturn(TWO_RUNS);

        delivery.taskMerged(EVENT.toString(), ID.toString(), "implement", "T1", MERGE.toString());

        var order = inOrder(runs);
        order.verify(runs).request(eq(FIRST), any());
        order.verify(runs).request(eq(SECOND), any());
        order.verify(runs).cancel(ID);
    }

    @Test
    void aRepeatThatFindsTheWorkCancelledStillStopsWhatWasRequestedBefore() {
        planned(WorkItemStatus.CANCELLED);
        when(tasks.merged(ID, "T1", MERGE)).thenReturn(new TaskWork(List.of(), null));

        delivery.taskMerged(EVENT.toString(), ID.toString(), "implement", "T1", MERGE.toString());

        verify(runs).cancel(ID);
        verify(runs, never()).request(any(), any());
    }

    @Test
    void cancelsTheRunWhenTheWorkItemWasCancelledAfterEnteringTheStage() {
        when(workItems.enterStage(ID, "implement", RUN, null)).thenReturn(true);
        var inProgress = view(WorkItemStatus.IN_PROGRESS);
        var cancelled = view(WorkItemStatus.CANCELLED);
        when(workItems.find(ID)).thenReturn(inProgress, inProgress, cancelled);

        delivery.started(EVENT.toString(), ID.toString());

        verify(runs).request(eq(RUN), any());
        verify(runs).cancel(ID);
    }

    @Test
    void leavesTheRunOfAnOpenWorkItem() {
        when(workItems.enterStage(ID, "implement", RUN, null)).thenReturn(true);
        var inProgress = view(WorkItemStatus.IN_PROGRESS);
        when(workItems.find(ID)).thenReturn(inProgress);

        delivery.started(EVENT.toString(), ID.toString());

        verify(runs).request(eq(RUN), any());
        verify(runs, never()).cancel(any());
    }

    @Test
    void requestsNoRunWhenTheStageIsHeldBack() {
        var inProgress = view(WorkItemStatus.IN_PROGRESS);
        when(workItems.find(ID)).thenReturn(inProgress);
        when(workItems.enterStage(ID, "implement", RUN, null)).thenReturn(false);

        delivery.started(EVENT.toString(), ID.toString());

        verifyNoInteractions(runs);
    }

    @Test
    void readsTheRoundCountInAStepBeforeItDecidesOnRework() throws Exception {
        var inProgress = view(WorkItemStatus.IN_PROGRESS);
        when(workItems.find(ID)).thenReturn(inProgress);
        when(workItems.rework(ID, "implement", RUN, TESTED)).thenReturn(true);

        defectsFound();

        var order = inOrder(dbos, workItems, runs);
        order.verify(dbos).runStep(any(ThrowingSupplier.class), argThat(named("countReworkRounds")));
        order.verify(workItems).find(ID);
        order.verify(dbos).runStep(any(ThrowingSupplier.class), argThat(named("rework")));
        order.verify(workItems).rework(ID, "implement", RUN, TESTED);
        order.verify(runs).request(eq(RUN), any());
    }

    @Test
    void blocksWhenTheCountReadHasReachedTheLimit() {
        var used = view(WorkItemStatus.IN_PROGRESS, 3);
        when(workItems.find(ID)).thenReturn(used);

        defectsFound();

        verify(workItems).block(eq(ID), eq(TESTED), contains("after 3 rework rounds"), eq(List.of("coder", "tester")));
        verifyNoInteractions(runs);
    }

    @Test
    void requestsNoRunWhenTheReworkIsNotAllowed() {
        var inProgress = view(WorkItemStatus.IN_PROGRESS);
        when(workItems.find(ID)).thenReturn(inProgress);
        when(workItems.rework(ID, "implement", RUN, TESTED)).thenReturn(false);

        defectsFound();

        verifyNoInteractions(runs);
    }

    @Test
    void cancelsTheReworkRunWhenTheWorkItemWasCancelledInBetween() {
        var inProgress = view(WorkItemStatus.IN_PROGRESS);
        var cancelled = view(WorkItemStatus.CANCELLED);
        // Read for the count, the workflow and the request, then again after it.
        when(workItems.find(ID)).thenReturn(inProgress, inProgress, inProgress, cancelled);
        when(workItems.rework(ID, "implement", RUN, TESTED)).thenReturn(true);

        defectsFound();

        verify(runs).request(eq(RUN), any());
        verify(runs).cancel(ID);
    }

    @Test
    void followsTheWorkflowOfTheWorkItemAndNotTheCurrentOne() {
        var older = new CompiledWorkflow("simple", "0.9.0", List.of(new Stage("design", "coder")));
        var item = view(WorkItemStatus.IN_PROGRESS, 0, older.ref());
        when(workItems.find(ID)).thenReturn(item);
        when(workflows.find(older.ref())).thenReturn(Optional.of(older));
        when(workflows.current()).thenReturn(SIMPLE);

        delivery.started(EVENT.toString(), ID.toString());

        verify(workItems).enterStage(ID, "design", RUN, null);
        verify(workflows, never()).current();
    }

    @Test
    void readsTheWorkflowInAStepBeforeItDecides() throws Exception {
        var inProgress = view(WorkItemStatus.IN_PROGRESS);
        when(workItems.find(ID)).thenReturn(inProgress);

        delivery.started(EVENT.toString(), ID.toString());

        var order = inOrder(dbos, workflows, workItems);
        order.verify(dbos).runStep(any(ThrowingSupplier.class), argThat(named("findWorkflow")));
        order.verify(workflows).find(SIMPLE.ref());
        order.verify(dbos).runStep(any(ThrowingSupplier.class), argThat(named("enterStage")));
        order.verify(workItems).enterStage(ID, "implement", RUN, null);
    }

    @Test
    void workFromABriefStartsAfterTheSpecificationAndARepeatDecidesTheSame() {
        var specifying = new CompiledWorkflow(
                "specified",
                "1.0.0",
                List.of(
                        new Stage(
                                "specify",
                                "analyst",
                                null,
                                new CompiledWorkflow.Gate("specify", Map.of("requester", new RiskTier(0))),
                                null),
                        new Stage("implement", "coder")));
        var item = view(WorkItemStatus.IN_PROGRESS, 0, specifying.ref());
        when(workItems.find(ID)).thenReturn(item);
        when(workflows.find(specifying.ref())).thenReturn(Optional.of(specifying));
        when(workItems.brief(ID))
                .thenReturn(Optional.of(new BriefView(
                        UUID.randomUUID(), true, "Title", "Do it", List.of(), "digest", "operator", Instant.EPOCH)));
        when(workItems.enterStage(ID, "implement", RUN, null)).thenReturn(true);

        delivery.started(EVENT.toString(), ID.toString());
        delivery.started(EVENT.toString(), ID.toString());

        verify(workItems, times(2)).enterStage(ID, "implement", RUN, null);
        verify(workItems, never()).enterStage(ID, "specify", RUN, null);
    }

    @Test
    void readsTheTierInAStepBeforeItDecidesAndDecidesTheSameWhenRepeated() throws Exception {
        var inProgress = view(WorkItemStatus.IN_PROGRESS);
        when(workItems.find(ID)).thenReturn(inProgress);
        when(gates.assess(ID, TESTED)).thenReturn(assessment(new RiskTier(2)));

        stageSucceeded();
        stageSucceeded();

        var order = inOrder(dbos, gates, workItems);
        order.verify(dbos).runStep(any(ThrowingSupplier.class), argThat(named("assessRisk")));
        order.verify(gates).assess(ID, TESTED);
        order.verify(dbos).runStep(any(ThrowingSupplier.class), argThat(named("findWorkflow")));
        order.verify(dbos).runStep(any(ThrowingSupplier.class), argThat(named("enterStage")));
        // Both times the same, with the same run for the next stage.
        verify(workItems, times(2)).enterStage(ID, "test", RUN, TESTED);
    }

    private static final CompiledWorkflow GATED = new CompiledWorkflow(
            "simple",
            "1.1.0",
            List.of(
                    new Stage("implement", "coder"),
                    new Stage(
                            "test",
                            "tester",
                            new Rework("implement", 3),
                            new Gate("implement", Map.of("code-owner", new RiskTier(2))))));

    @Test
    void opensTheGateInTwoStepsUnderTheEventIdAlsoWhenRepeated() throws Exception {
        gated();
        when(workItems.awaitApproval(ID, TESTED)).thenReturn(true);

        testSucceeded();
        testSucceeded();

        var order = inOrder(dbos, workItems, gates);
        order.verify(dbos).runStep(any(ThrowingSupplier.class), argThat(named("awaitApproval")));
        order.verify(workItems).awaitApproval(ID, TESTED);
        order.verify(dbos).runStep(any(ThrowingRunnable.class), argThat(named("openGate")));
        order.verify(gates).open(EVENT, ID, "test", TESTED, List.of("code-owner"));
        // The same ID both times, so that the second opens none.
        verify(gates, times(2)).open(EVENT, ID, "test", TESTED, List.of("code-owner"));
        verify(gates, never()).withdraw(any());
        verify(workItems, never()).complete(any(), any());
        verifyNoInteractions(runs);
    }

    @Test
    void opensNoGateWhenTheWorkItemDoesNotAwaitIt() {
        gated();
        when(workItems.awaitApproval(ID, TESTED)).thenReturn(false);

        testSucceeded();

        verify(gates, never()).open(any(), any(), any(), any(), any());
    }

    @Test
    void withdrawsTheGateWhenTheWorkItemWasCancelledInBetween() {
        var waiting = view(WorkItemStatus.AWAITING_APPROVAL, 0, GATED.ref());
        var cancelled = view(WorkItemStatus.CANCELLED, 0, GATED.ref());
        // Read for the workflow, then again after opening.
        when(workItems.find(ID)).thenReturn(waiting, cancelled);
        when(workflows.find(GATED.ref())).thenReturn(Optional.of(GATED));
        when(gates.assess(ID, TESTED)).thenReturn(assessment(new RiskTier(2)));
        when(workItems.awaitApproval(ID, TESTED)).thenReturn(true);

        testSucceeded();

        var order = inOrder(gates);
        order.verify(gates).open(EVENT, ID, "test", TESTED, List.of("code-owner"));
        order.verify(gates).withdraw(ID);
    }

    @Test
    void completesAfterAnApprovalOfTheLastGate() {
        gated();

        delivery.gateDecided(
                EVENT.toString(), ID.toString(), "test", TESTED.value().toString(), true, null);

        verify(workItems).complete(ID, TESTED);
        verifyNoInteractions(runs);
    }

    @Test
    void returnsWithTheCommentAndRequestsARunOnceTheWorkItemAllowsIt() {
        gated();
        when(workItems.requestChanges(ID, "implement", RUN, TESTED, "Rename it")).thenReturn(true);

        delivery.gateDecided(
                EVENT.toString(), ID.toString(), "test", TESTED.value().toString(), false, "Rename it");

        verify(workItems).requestChanges(ID, "implement", RUN, TESTED, "Rename it");
        verify(runs).request(eq(RUN), any());
    }

    @Test
    void cancellingCancelsTheRunsAndWithdrawsTheGateAndTheChangeSet() {
        delivery.cancelled(EVENT.toString(), ID.toString());

        verify(runs).cancel(ID);
        verify(gates).withdraw(ID);
        verify(changeDelivery).withdraw(ID);
    }

    @Test
    void awaitsDeliveryInsteadOfCompletingWhenTheRepositoryDelivers() throws Exception {
        gated();
        when(changeDelivery.delivers("demo")).thenReturn(true);

        delivery.gateDecided(
                EVENT.toString(), ID.toString(), "test", TESTED.value().toString(), true, null);

        var order = inOrder(dbos, workItems, changeDelivery);
        order.verify(dbos).runStep(any(ThrowingSupplier.class), argThat(named("findDelivery")));
        order.verify(changeDelivery).delivers("demo");
        order.verify(dbos).runStep(any(ThrowingRunnable.class), argThat(named("awaitDelivery")));
        order.verify(workItems).awaitDelivery(ID, TESTED);
        verify(workItems, never()).complete(any(), any());
    }

    @Test
    void decidesTheSameWhenRepeatedWhateverTheConfigurationSaysByThen() {
        gated();
        when(changeDelivery.delivers("demo")).thenReturn(true, false);

        // The step result of the first run is stored by DBOS; here each repetition reads again, as a fresh run does.
        delivery.gateDecided(
                EVENT.toString(), ID.toString(), "test", TESTED.value().toString(), true, null);
        verify(workItems).awaitDelivery(ID, TESTED);
        verify(workItems, never()).complete(any(), any());
    }

    @Test
    void completesWhenTheRepositoryDoesNotDeliver() {
        gated();
        when(changeDelivery.delivers("demo")).thenReturn(false);

        delivery.gateDecided(
                EVENT.toString(), ID.toString(), "test", TESTED.value().toString(), true, null);

        verify(workItems).complete(ID, TESTED);
        verify(workItems, never()).awaitDelivery(any(), any());
    }

    @Test
    void anEmptyChangeCompletesTheWorkItemForTheRunItWaitsFor() {
        delivery.delivered(EVENT.toString(), ID.toString(), TESTED.value().toString(), false);

        verify(workItems).complete(ID, TESTED);
        verify(workItems, never()).inReview(any(), any());
        verifyNoInteractions(runs);
    }

    @Test
    void anOpenPullRequestPutsTheWorkItemInReviewForTheRunItWaitsFor() {
        delivery.delivered(EVENT.toString(), ID.toString(), TESTED.value().toString(), true);

        verify(workItems).inReview(ID, TESTED);
        verify(workItems, never()).complete(any(), any());
        verifyNoInteractions(runs);
    }

    @Test
    void checksReturnToTheFirstStageAndRequestARun() {
        when(workItems.find(ID)).thenReturn(view(WorkItemStatus.IN_REVIEW, 1));
        when(workItems.revise(ID, "implement", RUN, TESTED, WorkItemView.Clarification.Kind.CHECKS, "build red", true))
                .thenReturn(true);

        delivery.feedbackReceived(EVENT.toString(), ID.toString(), TESTED.value().toString(), "CHECKS", "build red", true);

        verify(workItems).revise(ID, "implement", RUN, TESTED, WorkItemView.Clarification.Kind.CHECKS, "build red", true);
        verify(runs).request(eq(RUN), any());
    }

    @Test
    void feedbackForAWorkItemThatDoesNotAcceptItRequestsNoRun() {
        when(workItems.find(ID)).thenReturn(view(WorkItemStatus.DONE));
        when(workItems.revise(any(), any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean()))
                .thenReturn(false);

        delivery.feedbackReceived(EVENT.toString(), ID.toString(), TESTED.value().toString(), "REVIEW", "rename", false);

        verifyNoInteractions(runs);
    }

    @Test
    void checksBlockWhenTheRoundsAreUsedUpAndAReviewNever() {
        when(workItems.find(ID)).thenReturn(view(WorkItemStatus.IN_REVIEW, 3));

        delivery.feedbackReceived(EVENT.toString(), ID.toString(), TESTED.value().toString(), "CHECKS", "build red", true);

        verify(workItems)
                .blockInReview(
                        eq(ID),
                        eq(TESTED),
                        eq("implement"),
                        contains("build red"),
                        eq(WorkItemView.Clarification.Kind.CHECKS),
                        eq("build red"),
                        eq(List.of("coder", "tester")));
        verify(workItems, never()).revise(any(), any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
        verifyNoInteractions(runs);
    }

    private static final CompiledWorkflow SPECIFIED = new CompiledWorkflow(
            "simple",
            "2.0.0",
            List.of(
                    new Stage("specify", "analyst", null, new Gate("specify", Map.of("requester", RiskTier.LOWEST))),
                    new Stage("implement", "coder"),
                    new Stage("test", "tester", new Rework("implement", 3))),
            CompiledWorkflow.Result.CHANGE,
            "implement");

    @Test
    void feedbackReturnsToTheNamedStageInTheSameStepsAsBefore() throws Exception {
        when(workflows.find(SPECIFIED.ref())).thenReturn(Optional.of(SPECIFIED));
        for (var kind : List.of("CHECKS", "REVIEW", "CONFLICT")) {
            org.mockito.Mockito.clearInvocations(dbos, runs);
            when(workItems.find(ID)).thenReturn(view(WorkItemStatus.IN_REVIEW, 0, SPECIFIED.ref()));
            when(workItems.revise(ID, "implement", RUN, TESTED, WorkItemView.Clarification.Kind.valueOf(kind), "text", false))
                    .thenReturn(true);

            delivery.feedbackReceived(EVENT.toString(), ID.toString(), TESTED.value().toString(), kind, "text", false);

            verify(runs).request(eq(RUN), argThat(task -> task.stage().equals("implement")));
            var order = inOrder(dbos);
            order.verify(dbos).runStep(any(ThrowingSupplier.class), argThat(named("countReworkRounds")));
            order.verify(dbos).runStep(any(ThrowingSupplier.class), argThat(named("findWorkflow")));
            order.verify(dbos).runStep(any(ThrowingSupplier.class), argThat(named("revise")));
            order.verify(dbos).runStep(any(ThrowingRunnable.class), argThat(named("requestRun")));
            org.mockito.Mockito.verifyNoMoreInteractions(dbos);
        }
    }

    private static Specification specification(int number, String summary) {
        return new Specification(
                number, "specify", "analyst", TESTED, java.time.Instant.EPOCH, "sha", summary,
                List.of(new Specification.Criterion("AC-1", "Halves round up")), List.of(), List.of(), "", null);
    }

    @Test
    void tellsLaterStagesTheLatestSpecificationAsApprovedAndItsOwnStageAsItsLast() {
        when(workflows.find(SPECIFIED.ref())).thenReturn(Optional.of(SPECIFIED));
        when(workItems.find(ID)).thenReturn(view(WorkItemStatus.IN_PROGRESS, 0, SPECIFIED.ref()));
        when(stageResults.specifications(ID))
                .thenReturn(List.of(specification(1, "rejected"), specification(2, "agreed")));
        when(workItems.enterStage(ID, "implement", RUN, TESTED)).thenReturn(true);
        when(workItems.requestChanges(ID, "specify", RUN, TESTED, "again")).thenReturn(true);

        delivery.gateDecided(
                EVENT.toString(), ID.toString(), "specify", TESTED.value().toString(), true, null);
        verify(runs).request(eq(RUN), argThat(task -> task.stage().equals("implement")
                && task.instructions().contains("The requester approved this specification")
                && task.instructions().contains("agreed")
                && !task.instructions().contains("rejected")));

        delivery.gateDecided(
                EVENT.toString(), ID.toString(), "specify", TESTED.value().toString(), false, "again");
        verify(runs).request(eq(RUN), argThat(task -> task.stage().equals("specify")
                && task.instructions().contains("your last version of the specification")
                && task.instructions().contains("agreed")
                && !task.instructions().contains("rejected")));
    }

    @Test
    void tellsACoderThatTheBriefOfACampaignIsTheApprovedSpecification() {
        when(workflows.find(SPECIFIED.ref())).thenReturn(Optional.of(SPECIFIED));
        when(workItems.find(ID)).thenReturn(view(WorkItemStatus.IN_PROGRESS, 0, SPECIFIED.ref()));
        when(stageResults.specifications(ID))
                .thenReturn(List.of(new Specification(
                        1, null, "", null, Instant.EPOCH, "digest", "Update the library",
                        List.of(new Specification.Criterion("C1", "It is updated")), List.of(), List.of(), "", null)));
        when(workItems.enterStage(ID, "implement", RUN, TESTED)).thenReturn(true);

        delivery.gateDecided(EVENT.toString(), ID.toString(), "specify", TESTED.value().toString(), true, null);

        verify(runs).request(eq(RUN), argThat(task -> task.instructions().contains("approved this specification")
                && task.instructions().contains("It is updated")));
    }

    @Test
    void opensTheGateOfASpecificationWhateverTheTier() {
        when(workflows.find(SPECIFIED.ref())).thenReturn(Optional.of(SPECIFIED));
        when(workItems.find(ID)).thenReturn(view(WorkItemStatus.IN_PROGRESS, 0, SPECIFIED.ref()));
        when(gates.assess(ID, TESTED)).thenReturn(assessment(RiskTier.LOWEST));
        when(workItems.awaitApproval(ID, TESTED)).thenReturn(true);

        delivery.stageSucceeded(EVENT.toString(), ID.toString(), "specify", TESTED.value().toString());

        verify(gates).open(EVENT, ID, "specify", TESTED, List.of("requester"));
        verifyNoInteractions(runs);
    }

    @Test
    void checksBlockAtTheNamedStageWhenTheRoundsAreUsedUp() {
        when(workflows.find(SPECIFIED.ref())).thenReturn(Optional.of(SPECIFIED));
        when(workItems.find(ID)).thenReturn(view(WorkItemStatus.IN_REVIEW, 3, SPECIFIED.ref()));

        delivery.feedbackReceived(EVENT.toString(), ID.toString(), TESTED.value().toString(), "CHECKS", "red", true);

        verify(workItems).blockInReview(eq(ID), eq(TESTED), eq("implement"), contains("red"), any(), eq("red"), eq(List.of("coder", "tester")));
        verifyNoInteractions(runs);
    }

    @Test
    void aReviewReturnsEvenWhenTheRoundsAreUsedUp() {
        when(workItems.find(ID)).thenReturn(view(WorkItemStatus.IN_REVIEW, 3));
        when(workItems.revise(ID, "implement", RUN, TESTED, WorkItemView.Clarification.Kind.REVIEW, "rename", false))
                .thenReturn(true);

        delivery.feedbackReceived(EVENT.toString(), ID.toString(), TESTED.value().toString(), "REVIEW", "rename", false);

        verify(runs).request(eq(RUN), any());
        verify(workItems, never()).blockInReview(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void aMergeFinishesTheWorkItemAndStopsItsRunsAndGates() {
        delivery.pullRequestMerged(EVENT.toString(), ID.toString());

        var order = inOrder(workItems, runs, gates);
        order.verify(workItems).merged(ID);
        order.verify(runs).cancel(ID);
        order.verify(gates).withdraw(ID);
    }

    @Test
    void aMergeDuringARoundStopsTheRunThatWasRequestedInBetween() {
        // The round requested its run after the merge was recorded; it reads the status again and cancels it.
        when(workItems.enterStage(ID, "implement", RUN, null)).thenReturn(true);
        when(workItems.find(ID)).thenReturn(view(WorkItemStatus.IN_PROGRESS), view(WorkItemStatus.IN_PROGRESS), view(WorkItemStatus.DONE));

        delivery.started(EVENT.toString(), ID.toString());

        verify(runs).cancel(ID);
    }

    @Test
    void aClosingCancelsTheWorkItemWithTheReason() {
        delivery.pullRequestClosed(EVENT.toString(), ID.toString());

        verify(workItems).closed(ID, "pull request closed");
    }

    @Test
    void aRepeatedFeedbackWorkflowDecidesWithTheCountFromBefore() throws Exception {
        when(workItems.find(ID)).thenReturn(view(WorkItemStatus.IN_REVIEW, 1));

        delivery.feedbackReceived(EVENT.toString(), ID.toString(), TESTED.value().toString(), "CHECKS", "red", true);

        verify(dbos).runStep(any(ThrowingSupplier.class), argThat(named("countReworkRounds")));
        verify(dbos).runStep(any(ThrowingSupplier.class), argThat(named("findWorkflow")));
    }

    @Test
    void aFailedDeliveryBlocksTheWorkItemWithItsReason() {
        delivery.deliveryFailed(EVENT.toString(), ID.toString(), TESTED.value().toString(), "App not installed");

        verify(workItems).block(ID, TESTED, "App not installed", List.of());
    }

    private static final CompiledWorkflow CHECKED = new CompiledWorkflow(
            "simple",
            "1.0.0",
            List.of(
                    new Stage("implement", "coder"),
                    new Stage("test", "tester", new Rework("implement", 3), null,
                            new Exit(Set.of(QualityCheck.SECRETS), Severity.HIGH, null))));

    private static final Criteria CRITERIA = new Criteria(Set.of(QualityCheck.SECRETS), Severity.HIGH, null);

    @Test
    void requestsTheVerificationUnderTheEventIdAlsoWhenRepeated() {
        checked(WorkItemStatus.IN_PROGRESS);

        testSucceeded();
        testSucceeded();

        verify(verifications, times(2)).request(EVENT, ID, TESTED, "test", CRITERIA);
        verify(verifications, never()).withdraw(any());
        verify(workItems, never()).complete(any(), any());
    }

    @Test
    void withdrawsTheVerificationWhenTheWorkItemWasCancelledInBetween() {
        checked(WorkItemStatus.CANCELLED);

        testSucceeded();

        verify(verifications).withdraw(ID);
    }

    @Test
    void aPassedVerificationGoesOn() {
        checked(WorkItemStatus.IN_PROGRESS);

        delivery.stageVerified(EVENT.toString(), ID.toString(), "test", TESTED.value().toString(), "PASSED", "met");

        verify(changeDelivery).delivers(any());
        verify(workItems).complete(ID, TESTED);
    }

    @Test
    void aFailedVerificationReworksAndABrokenOneBlocks() {
        checked(WorkItemStatus.IN_PROGRESS);
        when(workItems.rework(ID, "implement", RUN, TESTED)).thenReturn(true);

        delivery.stageVerified(EVENT.toString(), ID.toString(), "test", TESTED.value().toString(), "FAILED", "a secret");
        delivery.stageVerified(EVENT.toString(), ID.toString(), "test", TESTED.value().toString(), "BROKEN", "no scanner");

        verify(workItems).rework(ID, "implement", RUN, TESTED);
        verify(runs).request(eq(RUN), any());
        verify(workItems).block(eq(ID), eq(TESTED), contains("no scanner"), eq(List.of()));
    }

    /** As for a run: what the work item does not accept, such as during a pause, requests nothing. */
    @Test
    void aVerificationForAPausedWorkItemRequestsNoRun() {
        checked(WorkItemStatus.PAUSED);
        when(workItems.rework(ID, "implement", RUN, TESTED)).thenReturn(false);

        delivery.stageVerified(EVENT.toString(), ID.toString(), "test", TESTED.value().toString(), "FAILED", "a secret");

        verify(runs, never()).request(any(), any());
    }

    @Test
    void cancellingWithdrawsTheVerification() {
        delivery.cancelled(EVENT.toString(), ID.toString());

        verify(verifications).withdraw(ID);
    }

    @Test
    void theRolesOfThePolicyOpenAGateThatTheWorkflowDoesNotHaveAndChangesReturnToTheStageOfFeedback() {
        when(workItems.find(ID)).thenReturn(view(WorkItemStatus.IN_PROGRESS));
        when(gates.assess(ID, TESTED)).thenReturn(assessment(new RiskTier(3), "code-owner", "security"));
        when(workItems.awaitApproval(ID, TESTED)).thenReturn(true);

        testSucceeded();

        verify(gates).open(EVENT, ID, "test", TESTED, List.of("code-owner", "security"));
        verify(workItems, never()).complete(any(), any());

        when(workItems.requestChanges(ID, "implement", RUN, TESTED, "Rename it")).thenReturn(true);
        delivery.gateDecided(
                EVENT.toString(), ID.toString(), "test", TESTED.value().toString(), false, "Rename it");
        verify(runs).request(eq(RUN), argThat(task -> task.stage().equals("implement")));
    }

    @Test
    void theRolesOfThePolicyReachTheGateAfterAVerification() {
        checked(WorkItemStatus.IN_PROGRESS);
        when(gates.assess(any(), any())).thenReturn(assessment(new RiskTier(2), "code-owner"));
        when(workItems.awaitApproval(ID, TESTED)).thenReturn(true);

        delivery.stageVerified(EVENT.toString(), ID.toString(), "test", TESTED.value().toString(), "PASSED", "met");

        verify(gates).open(EVENT, ID, "test", TESTED, List.of("code-owner"));
        verify(changeDelivery, never()).delivers(any());
    }

    /** Whatever would have come next: a stage, a gate, a verification, a delivery or the posting of a review. */
    @Test
    void withoutADecisionOfThePolicyNothingFollowsAndTheReasonIsShown() {
        when(workItems.find(ID)).thenReturn(view(WorkItemStatus.IN_PROGRESS));
        when(gates.assess(any(), any())).thenThrow(new IllegalStateException("No policy version is active"));

        stageSucceeded();
        testSucceeded();
        delivery.stageVerified(EVENT.toString(), ID.toString(), "test", TESTED.value().toString(), "PASSED", "met");
        reviewing(WorkItemStatus.IN_PROGRESS);
        delivery.defectsFound(EVENT.toString(), ID.toString(), "security", "a hole", TESTED.value().toString());

        verify(workItems, times(4)).block(eq(ID), eq(TESTED), contains("No policy version is active"), eq(List.of()));
        verify(workItems, never()).enterStage(any(), any(), any(), any());
        verify(workItems, never()).awaitApproval(any(), any());
        verify(workItems, never()).awaitDelivery(any(), any());
        verify(workItems, never()).complete(any(), any());
        verify(gates, never()).open(any(), any(), any(), any(), any());
        verifyNoInteractions(runs, verifications, changeDelivery);
    }

    @Test
    void aRetryAfterAMissingDecisionRunsTheStageAgainAndAssessesIt() {
        when(workItems.find(ID)).thenReturn(view(WorkItemStatus.IN_PROGRESS));
        when(gates.assess(ID, TESTED))
                .thenThrow(new IllegalStateException("down"))
                .thenReturn(assessment(new RiskTier(1)));
        testSucceeded();
        verify(workItems).block(eq(ID), eq(TESTED), contains("after stage 'test'"), eq(List.of()));

        // What the retry of a person records.
        when(workItems.enterStage(ID, "test", TESTED, TESTED)).thenReturn(true);
        delivery.stageRequested(EVENT.toString(), ID.toString(), "test", TESTED.value().toString());
        verify(runs).request(eq(TESTED), argThat(task -> task.stage().equals("test")));

        testSucceeded();
        verify(workItems).complete(ID, TESTED);
    }

    /** A failure of the engine is not one of the policy: DBOS recovers the workflow. */
    @Test
    void aFailureOfTheEngineBlocksNothing() throws Exception {
        when(dbos.runStep(any(ThrowingSupplier.class), argThat(named("assessRisk"))))
                .thenThrow(new IllegalStateException("shutting down"));

        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, this::testSucceeded);

        verifyNoInteractions(workItems);
    }

    private void checked(WorkItemStatus status) {
        when(workflows.find(SIMPLE.ref())).thenReturn(Optional.of(CHECKED));
        var view = view(status);
        when(workItems.find(ID)).thenReturn(view);
        when(gates.assess(any(), any())).thenReturn(assessment(new RiskTier(1)));
    }

    private void gated() {
        var waiting = view(WorkItemStatus.AWAITING_APPROVAL, 0, GATED.ref());
        when(workItems.find(ID)).thenReturn(waiting);
        when(workflows.find(GATED.ref())).thenReturn(Optional.of(GATED));
        when(gates.assess(ID, TESTED)).thenReturn(assessment(new RiskTier(2)));
    }

    private void testSucceeded() {
        delivery.stageSucceeded(EVENT.toString(), ID.toString(), "test", TESTED.value().toString());
    }

    private void stageSucceeded() {
        delivery.stageSucceeded(EVENT.toString(), ID.toString(), "implement", TESTED.value().toString());
    }

    private void defectsFound() {
        delivery.defectsFound(EVENT.toString(), ID.toString(), "test", "off by one", TESTED.value().toString());
    }

    private static ArgumentMatcher<StepOptions> named(String name) {
        return options -> options != null && options.name().equals(name);
    }

    private static Optional<WorkItemView> view(WorkItemStatus status) {
        return view(status, 0);
    }

    private static Optional<WorkItemView> view(WorkItemStatus status, int reworkRounds) {
        return view(status, reworkRounds, SIMPLE.ref());
    }

    private static Optional<WorkItemView> view(WorkItemStatus status, int reworkRounds, WorkflowRef workflow) {
        return Optional.of(new WorkItemView(
                ID, "demo", "default", "Do it", status, "implement", null, List.of(), reworkRounds, workflow, "requester", false));
    }
}
