package dev.asf.workmanagement.core.domain.model;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.ActionNotAllowedException;
import dev.asf.workmanagement.core.AnotherQuestionException;
import dev.asf.workmanagement.core.domain.event.DeliveryRequestedEvent;
import dev.asf.workmanagement.core.domain.event.IntentReceivedEvent;
import dev.asf.workmanagement.core.domain.event.DiagnosisRequestedEvent;
import dev.asf.workmanagement.core.domain.event.ReviewRequestedEvent;
import dev.asf.workmanagement.core.domain.event.ReworkRoundStartedEvent;
import dev.asf.workmanagement.core.domain.event.StageRequestedEvent;
import dev.asf.workmanagement.core.domain.event.WorkItemActionTakenEvent;
import dev.asf.workmanagement.core.domain.event.WorkItemBlockedEvent;
import dev.asf.workmanagement.core.domain.event.WorkItemCancelledEvent;
import dev.asf.workmanagement.core.domain.event.WorkItemDoneEvent;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.model.Entity;

/** Aggregate root: owns the lifecycle state of one unit of delivery. */
public class WorkItem extends Entity {

    private final WorkItemId id;
    private final UUID intentId;
    private final String repository;
    private final String project;
    private final String description;
    private final WorkflowRef workflow;
    private WorkItemStatus status;
    private String stage;
    private String blockedReason;
    private RunId runId;
    private String dueStage;
    private int reworkRounds;
    private final List<Clarification> clarifications;
    private boolean awaitingApproval;
    private boolean delivering;
    private boolean inReview;
    private final Instant receivedAt;
    /** The pull request that the work item reviews, or null. */
    private Integer reviewNumber;
    private String reviewUrl;
    /** The commit whose failed build the work item diagnoses, or null. */
    private String diagnosisCommit;
    /** The deployed commit of the incident that the work item analyses, or null. */
    private String incidentCommit;
    /** The piece of a requirement that the work item implements, or null. */
    private RequirementLink requirement;
    /** The campaign that the work item belongs to, or null. */
    private CampaignLink campaign;
    /** Why its requester said that it cannot wait for an iteration, or null. */
    private String urgentReason;

    private WorkItem(
            WorkItemId id,
            UUID intentId,
            String repository,
            String project,
            String description,
            WorkItemStatus status,
            String stage,
            String blockedReason,
            RunId runId,
            String dueStage,
            int reworkRounds,
            List<Clarification> clarifications,
            WorkflowRef workflow,
            boolean awaitingApproval,
            boolean delivering,
            boolean inReview,
            Instant receivedAt) {
        this.receivedAt = receivedAt;
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.intentId = Objects.requireNonNull(intentId, "intentId must not be null");
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.project = Objects.requireNonNull(project, "project must not be null");
        this.description = Objects.requireNonNull(description, "description must not be null");
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.stage = stage;
        this.blockedReason = blockedReason;
        this.runId = runId;
        this.dueStage = dueStage;
        this.reworkRounds = reworkRounds;
        this.clarifications = new ArrayList<>(clarifications);
        this.workflow = Objects.requireNonNull(workflow, "workflow must not be null");
        this.awaitingApproval = awaitingApproval;
        this.delivering = delivering;
        this.inReview = inReview;
    }

    /** The work that a new intent asks for. It stays in {@code project} and follows {@code workflow} from start to end. */
    public static WorkItem createNew(Intent intent, String project, WorkflowRef workflow) {
        var workItem = create(intent, project, workflow);
        workItem.publishEvent(IntentReceivedEvent.of(workItem.id, intent.requester()));
        return workItem;
    }

    /**
     * The review of the pull request {@code number}, which a person asked for with {@code intent}. Its first stage
     * starts only when the pull request has been imported.
     */
    public static WorkItem createReview(
            Intent intent, String project, WorkflowRef workflow, int number, String url) {
        var workItem = create(intent, project, workflow);
        workItem.reviewNumber = number;
        workItem.reviewUrl = Objects.requireNonNull(url, "url must not be null");
        workItem.publishEvent(
                ReviewRequestedEvent.of(workItem.id, intent.requester(), workItem.repository, number));
        return workItem;
    }

    /**
     * The diagnosis of the failed build of {@code commit}: of the pull request {@code number} with its {@code url},
     * or, without one, of the base branch. Its stage starts only when the build has been read.
     */
    public static WorkItem createDiagnosis(
            WorkItemId id,
            Intent intent,
            String project,
            WorkflowRef workflow,
            String commit,
            Integer number,
            String url) {
        var workItem = create(id, intent, project, workflow);
        workItem.diagnosisCommit = Objects.requireNonNull(commit, "commit must not be null");
        workItem.reviewNumber = number;
        workItem.reviewUrl = url;
        workItem.publishEvent(DiagnosisRequestedEvent.of(
                workItem.id, intent.requester(), workItem.repository, number, commit));
        return workItem;
    }

    /** The analysis of an incident at the deployed {@code commit}. Its stage starts when the incident is prepared. */
    public static WorkItem createIncident(
            WorkItemId id, Intent intent, String project, WorkflowRef workflow, String commit) {
        var workItem = create(id, intent, project, workflow);
        workItem.incidentCommit = Objects.requireNonNull(commit, "commit must not be null");
        return workItem;
    }

    /** Sets what a stored work item analyses. */
    public WorkItem analysing(String commit) {
        incidentCommit = commit;
        return this;
    }

    /** The deployed commit of the incident that the work item analyses, or null. */
    public String incidentCommit() {
        return incidentCommit;
    }

    /** Sets what a stored work item diagnoses. */
    public WorkItem diagnosing(String commit) {
        diagnosisCommit = commit;
        return this;
    }

    /** The commit whose failed build the work item diagnoses, or null. */
    public String diagnosisCommit() {
        return diagnosisCommit;
    }

    /** The work of a piece of a requirement. It follows its workflow as any other. */
    public static WorkItem createForRequirement(
            WorkItemId id, Intent intent, String project, WorkflowRef workflow, RequirementLink requirement) {
        var workItem = create(id, intent, project, workflow);
        workItem.requirement = Objects.requireNonNull(requirement, "requirement must not be null");
        workItem.publishEvent(IntentReceivedEvent.of(workItem.id, intent.requester()));
        return workItem;
    }

    /** The work of a campaign in one of its repositories. It follows its workflow as any other. */
    public static WorkItem createForCampaign(
            WorkItemId id, Intent intent, String project, WorkflowRef workflow, CampaignLink campaign) {
        var workItem = create(id, intent, project, workflow);
        workItem.campaign = Objects.requireNonNull(campaign, "campaign must not be null");
        workItem.publishEvent(IntentReceivedEvent.of(workItem.id, intent.requester()));
        return workItem;
    }

    /** The work that the label of an issue asks for. It follows its workflow as any other. */
    public static WorkItem createForIssue(WorkItemId id, Intent intent, String project, WorkflowRef workflow) {
        var workItem = create(id, intent, project, workflow);
        workItem.publishEvent(IntentReceivedEvent.of(workItem.id, intent.requester()));
        return workItem;
    }

    /** Sets the campaign of a stored work item. */
    public WorkItem inCampaign(CampaignLink link) {
        campaign = link;
        return this;
    }

    /** Null for work that belongs to no campaign. It never changes. */
    public CampaignLink campaign() {
        return campaign;
    }

    /** Sets what a stored work item implements. */
    public WorkItem implementing(RequirementLink link) {
        requirement = link;
        return this;
    }

    /** Sets the reason that came with the intent. */
    public WorkItem urgent(String reason) {
        urgentReason = reason;
        return this;
    }

    /** Sets what a stored work item reviews. */
    public WorkItem reviewing(Integer number, String url) {
        reviewNumber = number;
        reviewUrl = url;
        return this;
    }

    private static WorkItem create(Intent intent, String project, WorkflowRef workflow) {
        return create(new WorkItemId(UUID.randomUUID()), intent, project, workflow);
    }

    private static WorkItem create(WorkItemId id, Intent intent, String project, WorkflowRef workflow) {
        return newWorkItem(id, intent, project, workflow).urgent(intent.urgentReason());
    }

    private static WorkItem newWorkItem(WorkItemId id, Intent intent, String project, WorkflowRef workflow) {
        return new WorkItem(
                id,
                intent.id(),
                intent.repository(),
                project,
                intent.text(),
                WorkItemStatus.RECEIVED,
                null,
                null,
                null,
                null,
                0,
                List.of(),
                workflow,
                false,
                false,
                false,
                intent.receivedAt());
    }

    /** A work item loaded from storage whose time of arrival is not needed. */
    public static WorkItem createExisting(
            WorkItemId id,
            UUID intentId,
            String repository,
            String project,
            String description,
            WorkItemStatus status,
            String stage,
            String blockedReason,
            RunId runId,
            String dueStage,
            int reworkRounds,
            List<Clarification> clarifications,
            WorkflowRef workflow,
            boolean awaitingApproval,
            boolean delivering,
            boolean inReview) {
        return createExisting(
                id,
                intentId,
                repository,
                project,
                description,
                status,
                stage,
                blockedReason,
                runId,
                dueStage,
                reworkRounds,
                clarifications,
                workflow,
                awaitingApproval,
                delivering,
                inReview,
                null);
    }

    /** A work item loaded from storage: no events. {@code receivedAt} is when its intent arrived. */
    public static WorkItem createExisting(
            WorkItemId id,
            UUID intentId,
            String repository,
            String project,
            String description,
            WorkItemStatus status,
            String stage,
            String blockedReason,
            RunId runId,
            String dueStage,
            int reworkRounds,
            List<Clarification> clarifications,
            WorkflowRef workflow,
            boolean awaitingApproval,
            boolean delivering,
            boolean inReview,
            Instant receivedAt) {
        return new WorkItem(
                id,
                intentId,
                repository,
                project,
                description,
                status,
                stage,
                blockedReason,
                runId,
                dueStage,
                reworkRounds,
                clarifications,
                workflow,
                awaitingApproval,
                delivering,
                inReview,
                receivedAt);
    }

    /**
     * The orchestrator starts {@code next} with the run {@code run}, because of the outcome of the run
     * {@code after}, which is null for the first stage. Returns whether that run may be requested: not if the
     * work item waits for another one, is cancelled, or is paused, which keeps the stage for later.
     */
    public boolean enterStage(String next, RunId run, RunId after) {
        if (status == WorkItemStatus.CANCELLED) {
            return false;
        }
        if (run.equals(runId)) {
            return dueStage == null;
        }
        if (!awaits(after)) {
            return false;
        }
        requireOpen();
        runId = run;
        blockedReason = null;
        awaitingApproval = false;
        inReview = false;
        if (status == WorkItemStatus.PAUSED) {
            dueStage = next;
            return false;
        }
        status = WorkItemStatus.IN_PROGRESS;
        stage = next;
        return true;
    }

    /**
     * Whether a task of the stage may start in the pass {@code pass}, which the work item waits for like for a run. A
     * paused work item remembers the stage as due, so that {@link #resume} requests it.
     */
    public boolean mayStartTasks(RunId pass) {
        if (!awaits(pass)) {
            return false;
        }
        if (status == WorkItemStatus.PAUSED) {
            dueStage = stage;
            return false;
        }
        return status == WorkItemStatus.IN_PROGRESS;
    }

    /**
     * As {@link #enterStage}, for the return to {@code next} because the run {@code after} found defects. The
     * round counts when the work item takes on the new run, so once however often this is repeated.
     */
    public boolean rework(String next, RunId run, RunId after) {
        var awaited = runId;
        var mayRequest = enterStage(next, run, after);
        if (!Objects.equals(awaited, runId)) {
            reworkRounds++;
            roundStarted(ReworkCause.DEFECTS);
        }
        return mayRequest;
    }

    /**
     * The stage that succeeded with the run {@code run} waits for people. Returns whether its gate may open: not
     * if the work item waits for another run, has ended or is blocked. A paused one stays paused and remembers it.
     */
    public boolean awaitApproval(RunId run) {
        if (status == WorkItemStatus.CANCELLED
                || status == WorkItemStatus.DONE
                || status == WorkItemStatus.BLOCKED
                || !awaits(run)) {
            return false;
        }
        awaitingApproval = true;
        if (status != WorkItemStatus.PAUSED) {
            status = WorkItemStatus.AWAITING_APPROVAL;
        }
        return true;
    }

    /**
     * The analysis of an incident waits for a decision about an action, also if it is blocked without one. Returns
     * the run that the work item waits for from now on, which is {@code run} if it waits for none, or null if it
     * cannot wait: it analyses nothing or has ended.
     */
    public RunId awaitAction(RunId run) {
        if (incidentCommit == null || status == WorkItemStatus.CANCELLED || status == WorkItemStatus.DONE) {
            return null;
        }
        if (runId == null) {
            runId = run;
        }
        awaitingApproval = true;
        delivering = false;
        blockedReason = null;
        dueStage = null;
        if (status != WorkItemStatus.PAUSED) {
            status = WorkItemStatus.AWAITING_APPROVAL;
        }
        return runId;
    }

    /**
     * As {@link #enterStage}, for the return to {@code next} because a person asked for changes to what the run
     * {@code after} produced. When the work item takes on the new run, it keeps the comment and allows the full
     * number of rework rounds again, so once however often this is repeated.
     */
    public boolean requestChanges(String next, RunId run, RunId after, String comment) {
        if (status == WorkItemStatus.DONE) {
            return false;
        }
        var awaited = runId;
        var reviewed = stage;
        var mayRequest = enterStage(next, run, after);
        if (!Objects.equals(awaited, runId)) {
            clarifications.add(Clarification.requestedChange(reviewed, comment));
            reworkRounds = 0;
            roundStarted(ReworkCause.REQUESTED_CHANGES);
        }
        return mayRequest;
    }

    /**
     * The last stage, and its gate, passed with the run {@code run}, and the change is to become a pull request.
     * Returns whether delivery may be requested: not if the work item waits for another run, has ended, is
     * blocked or is in delivery already, so that a repeated call records nothing.
     */
    public boolean awaitDelivery(RunId run) {
        if (status == WorkItemStatus.CANCELLED
                || status == WorkItemStatus.DONE
                || status == WorkItemStatus.BLOCKED
                || status == WorkItemStatus.DELIVERING
                || !awaits(run)) {
            return false;
        }
        status = WorkItemStatus.DELIVERING;
        delivering = true;
        inReview = false;
        dueStage = null;
        awaitingApproval = false;
        publishEvent(DeliveryRequestedEvent.of(id, run));
        return true;
    }

    /** The last stage succeeded with the run {@code run}, or its pull request is open. */
    public void complete(RunId run) {
        if (status == WorkItemStatus.CANCELLED || !awaits(run)) {
            return;
        }
        done();
        status = WorkItemStatus.DONE;
        blockedReason = null;
        dueStage = null;
        awaitingApproval = false;
        delivering = false;
        inReview = false;
    }

    /**
     * The pull request that delivery opened for the run {@code run} is open. The work item waits for people, and
     * feedback names {@code run} as the run it follows. Repeating it changes nothing.
     */
    public boolean inReview(RunId run) {
        if (status != WorkItemStatus.DELIVERING || !awaits(run)) {
            return false;
        }
        status = WorkItemStatus.IN_REVIEW;
        delivering = false;
        inReview = true;
        return true;
    }

    /**
     * As {@link #enterStage}, for the return to {@code next} because feedback of the type {@code kind} came in on
     * the pull request of the run {@code after}. Applies only in review, also when paused from there. When the
     * work item takes on the new run, it keeps {@code text} for every later run, and either counts one rework
     * round ({@code countsAsRound}) or, for a review, allows the full number of rounds again. Repeating it, or
     * for any other run, changes nothing.
     */
    public boolean revise(
            String next, RunId run, RunId after, Clarification.Kind kind, String text, boolean countsAsRound) {
        if (run.equals(runId)) {
            return status != WorkItemStatus.CANCELLED && dueStage == null;
        }
        if (!isInReview() || !awaits(after)) {
            return false;
        }
        var reviewed = stage;
        var mayRequest = enterStage(next, run, after);
        clarifications.add(Clarification.feedback(reviewed, kind, text));
        if (kind == Clarification.Kind.REVIEW) {
            reworkRounds = 0;
        } else if (countsAsRound) {
            reworkRounds++;
        }
        roundStarted(cause(kind));
        return mayRequest;
    }

    /**
     * Feedback came in on the pull request of the run {@code after}, but the rounds are used up. The work item
     * is blocked at {@code firstStage}, so that a retry or an answer runs it with the feedback. Only in review.
     * {@code roundsUsedBy} are the agent roles that took part in the rounds.
     */
    public void blockInReview(
            RunId after,
            String firstStage,
            String reason,
            Clarification.Kind kind,
            String text,
            List<String> roundsUsedBy) {
        if (!isInReview() || !awaits(after)) {
            return;
        }
        clarifications.add(Clarification.feedback(stage, kind, text));
        stage = firstStage;
        blocked(BlockCause.CHECKS, roundsUsedBy);
        status = WorkItemStatus.BLOCKED;
        blockedReason = reason;
        awaitingApproval = false;
        delivering = false;
        inReview = false;
        dueStage = null;
    }

    /** Before the change of the status: only a change records it. */
    private void done() {
        if (status != WorkItemStatus.DONE) {
            publishEvent(WorkItemDoneEvent.of(id, repository, workflow, receivedAt));
        }
    }

    private void blocked(BlockCause cause, List<String> roundsUsedBy) {
        if (status != WorkItemStatus.BLOCKED) {
            publishEvent(WorkItemBlockedEvent.of(id, repository, cause, roundsUsedBy));
        }
    }

    private void roundStarted(ReworkCause cause) {
        publishEvent(ReworkRoundStartedEvent.of(id, repository, workflow, cause));
    }

    private static ReworkCause cause(Clarification.Kind kind) {
        return switch (kind) {
            case REVIEW -> ReworkCause.REVIEW;
            case CHECKS -> ReworkCause.CHECKS;
            case CONFLICT -> ReworkCause.CONFLICT;
            case ANSWER, REQUESTED_CHANGE -> throw new IllegalArgumentException("Not feedback: " + kind);
        };
    }

    private boolean isInReview() {
        return status == WorkItemStatus.IN_REVIEW || (status == WorkItemStatus.PAUSED && inReview);
    }

    /**
     * People merged the pull request: the work is done in every status but {@code CANCELLED}, whatever it was
     * doing. Repeating it changes nothing.
     */
    public void merged() {
        if (status == WorkItemStatus.CANCELLED || status == WorkItemStatus.DONE) {
            return;
        }
        done();
        status = WorkItemStatus.DONE;
        blockedReason = null;
        dueStage = null;
        awaitingApproval = false;
        delivering = false;
        inReview = false;
    }

    /**
     * People closed the pull request without merging it. Ends the work for good with {@code reason}, which stays
     * visible as the reason. Nothing happens to a work item that has ended.
     */
    public void closed(String reason) {
        if (status == WorkItemStatus.CANCELLED || status == WorkItemStatus.DONE) {
            return;
        }
        endCancelled();
        blockedReason = reason;
    }

    /** The run {@code run} failed. */
    public void block(RunId run, String reason) {
        block(run, reason, List.of());
    }

    /**
     * What followed from the run {@code run} needs a person. {@code roundsUsedBy} are the agent roles that took part in
     * the rework rounds if these are used up, and empty for any other reason.
     */
    public void block(RunId run, String reason, List<String> roundsUsedBy) {
        if (status == WorkItemStatus.CANCELLED || !awaits(run)) {
            return;
        }
        requireOpen();
        blocked(delivering ? BlockCause.DELIVERY : BlockCause.STAGE, roundsUsedBy);
        status = WorkItemStatus.BLOCKED;
        blockedReason = reason;
        awaitingApproval = false;
    }

    /**
     * Runs the blocked stage again, and allows the full number of rework rounds again. A work item that was
     * blocked in delivery requests delivery again, with the same run and no agent.
     */
    public void retry(String actor) {
        requireAllowed(WorkItemAction.RETRY);
        acted(WorkItemAction.RETRY, actor);
        runAgain();
    }

    private void runAgain() {
        if (delivering) {
            status = WorkItemStatus.DELIVERING;
            blockedReason = null;
            publishEvent(DeliveryRequestedEvent.of(id, runId));
            return;
        }
        if (stage == null && diagnosisCommit != null) {
            // Blocked before the first stage: reading the build failed, so it is requested again.
            status = WorkItemStatus.RECEIVED;
            blockedReason = null;
            publishEvent(DiagnosisRequestedEvent.of(id, null, repository, reviewNumber, diagnosisCommit));
            return;
        }
        if (stage == null && reviewNumber != null) {
            // Blocked before the first stage: the import of the pull request failed, so it is requested again.
            status = WorkItemStatus.RECEIVED;
            blockedReason = null;
            publishEvent(ReviewRequestedEvent.of(id, null, repository, reviewNumber));
            return;
        }
        status = WorkItemStatus.IN_PROGRESS;
        blockedReason = null;
        reworkRounds = 0;
        requestStage(stage);
    }

    /**
     * The digest of the question that an answer would answer now, or null if none can be given. It is the same for the
     * same block, also after a retry that ends with it again, and another one after every answer.
     */
    public String openQuestion() {
        if (status != WorkItemStatus.BLOCKED || !allowedActions().contains(WorkItemAction.ANSWER)) {
            return null;
        }
        var question = stage.length() + ":" + stage + clarifications.size() + ":" + blockedReason;
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(question.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** As {@link #answer(String, String)}, only if {@code question} is still the {@link #openQuestion}. */
    public void answer(String answer, String actor, String question) {
        if (question != null && !question.equals(openQuestion())) {
            throw new AnotherQuestionException();
        }
        answer(answer, actor);
    }

    /** Keeps what a person says about the block, and runs the blocked stage again. */
    public void answer(String answer, String actor) {
        requireAllowed(WorkItemAction.ANSWER);
        clarifications.add(new Clarification(stage, blockedReason, answer));
        acted(WorkItemAction.ANSWER, actor);
        runAgain();
    }

    /** Ends the work for good. Repeating it has no effect. */
    public void cancel(String actor) {
        if (status == WorkItemStatus.CANCELLED) {
            return;
        }
        requireAllowed(WorkItemAction.CANCEL);
        acted(WorkItemAction.CANCEL, actor);
        endCancelled();
    }

    /** The end that the system itself brings about, as when people close the pull request: no person acted. */
    private void endCancelled() {
        if (status == WorkItemStatus.CANCELLED) {
            return;
        }
        if (status == WorkItemStatus.DONE) {
            throw new ActionNotAllowedException(status);
        }
        status = WorkItemStatus.CANCELLED;
        blockedReason = null;
        dueStage = null;
        awaitingApproval = false;
        delivering = false;
        inReview = false;
        publishEvent(WorkItemCancelledEvent.of(id, repository, workflow, receivedAt));
    }

    /** Holds back the next stage. A run that was already requested goes on. */
    public void pause(String actor) {
        requireAllowed(WorkItemAction.PAUSE);
        acted(WorkItemAction.PAUSE, actor);
        status = WorkItemStatus.PAUSED;
    }

    /** Requests the stage that became due during the pause, if there is one. */
    public void resume(String actor) {
        requireAllowed(WorkItemAction.RESUME);
        acted(WorkItemAction.RESUME, actor);
        if (dueStage == null) {
            if (awaitingApproval) {
                status = WorkItemStatus.AWAITING_APPROVAL;
                return;
            }
            if (inReview) {
                status = WorkItemStatus.IN_REVIEW;
                return;
            }
            status = stage == null ? WorkItemStatus.RECEIVED : WorkItemStatus.IN_PROGRESS;
            return;
        }
        status = WorkItemStatus.IN_PROGRESS;
        stage = dueStage;
        dueStage = null;
        requestStage(stage);
    }

    /** Records that a person acted, after the check that the action is allowed. */
    private void acted(WorkItemAction action, String actor) {
        publishEvent(WorkItemActionTakenEvent.of(id, action, actor));
    }

    /** A new run ID, so that what is still to come about earlier runs is ignored. */
    private void requestStage(String requested) {
        runId = new RunId(UUID.randomUUID());
        publishEvent(StageRequestedEvent.of(id, requested, runId));
    }

    /** Work items from before the run ID was stored have none; they accept the outcome of any run. */
    private boolean awaits(RunId run) {
        return runId == null || runId.equals(run);
    }

    /**
     * What a person can do now, whoever asks. The methods that carry out an action refuse every other one. A
     * repeated {@link #cancel} is not refused, but it does nothing, so it is not among them.
     */
    public Set<WorkItemAction> allowedActions() {
        return actionsIn(status, stage, delivering);
    }

    /** The same rule for lists, which do not load work items. */
    public static Set<WorkItemAction> actionsIn(WorkItemStatus status, String stage, boolean delivering) {
        return switch (status) {
            case RECEIVED, IN_PROGRESS, AWAITING_APPROVAL, IN_REVIEW ->
                EnumSet.of(WorkItemAction.CANCEL, WorkItemAction.PAUSE);
            // In delivery and before the first stage, no agent would read an answer.
            case BLOCKED -> delivering || stage == null
                    ? EnumSet.of(WorkItemAction.RETRY, WorkItemAction.CANCEL)
                    : EnumSet.of(WorkItemAction.ANSWER, WorkItemAction.RETRY, WorkItemAction.CANCEL);
            case PAUSED -> EnumSet.of(WorkItemAction.CANCEL, WorkItemAction.RESUME);
            case DELIVERING -> EnumSet.of(WorkItemAction.CANCEL);
            case DONE, CANCELLED -> EnumSet.noneOf(WorkItemAction.class);
        };
    }

    private void requireAllowed(WorkItemAction action) {
        if (!allowedActions().contains(action)) {
            throw new ActionNotAllowedException(status);
        }
    }

    /** Whether every stage and gate has passed: in delivery, also while blocked or paused there, and afterwards. */
    public boolean passedAllStages() {
        return status == WorkItemStatus.DONE || delivering || inReview;
    }

    /** When the intent arrived. */
    public Instant receivedAt() {
        return receivedAt;
    }

    private void requireOpen() {
        if (status == WorkItemStatus.DONE) {
            throw new IllegalStateException("Work item " + id + " is already done");
        }
    }

    /** The number of the pull request that the work item reviews, or null. */
    public Integer reviewNumber() {
        return reviewNumber;
    }

    public String reviewUrl() {
        return reviewUrl;
    }

    /** Why the work could not wait for the next iteration, in the words of its requester; null if they said nothing. */
    public String urgentReason() {
        return urgentReason;
    }

    /** What it implements of a requirement; null for work that people asked for by itself. It never changes. */
    public RequirementLink requirement() {
        return requirement;
    }

    public WorkItemId id() {
        return id;
    }

    public UUID intentId() {
        return intentId;
    }

    /** The key of the project that the work belonged to when it was submitted. */
    public String project() {
        return project;
    }

    public String repository() {
        return repository;
    }

    public String description() {
        return description;
    }

    /** The version of the workflow that was current when the intent was accepted. It never changes. */
    public WorkflowRef workflow() {
        return workflow;
    }

    public WorkItemStatus status() {
        return status;
    }

    /** Null until the first stage starts. */
    public String stage() {
        return stage;
    }

    /** Set only while the work item is blocked. */
    public String blockedReason() {
        return blockedReason;
    }

    /** The run whose outcome the work item waits for. Null before the first stage. */
    public RunId runId() {
        return runId;
    }

    /** The stage that waits for the pause to end, or null. */
    public String dueStage() {
        return dueStage;
    }

    /** True from the request for delivery until the work item is done; also while it is blocked in delivery. */
    public boolean delivering() {
        return delivering;
    }

    /** True from the opening of the pull request until feedback returns the work to the stages; kept in a pause. */
    public boolean inReview() {
        return inReview;
    }

    /** Also true while a work item that awaits approval is paused. */
    public boolean awaitingApproval() {
        return awaitingApproval;
    }

    /**
     * The returns to an earlier stage since the start, or since a person last retried, answered or asked for
     * changes.
     */
    public int reworkRounds() {
        return reworkRounds;
    }

    /** Oldest first. */
    public List<Clarification> clarifications() {
        return List.copyOf(clarifications);
    }
}
