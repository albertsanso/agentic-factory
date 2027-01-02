package dev.asf.channels.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: one thing that people should know, with the messages about it. {@code gateId} is that of a
 * {@link NoticeKind#GATE} notice, {@code result} and {@code pullRequestUrl} (which may be null) those of a
 * {@link NoticeKind#RESULT}, {@code project} and {@code release} those of a {@link NoticeKind#RELEASE}, which has no work
 * item, {@code budget} that of a {@link NoticeKind#BUDGET}. A {@link NoticeKind#BROKEN_BRANCH}
 * has the {@code commit}, the login of its {@code author} (which may be null) and, as {@code pullRequestUrl}, the
 * address of the comment about it.
 *
 * <p>A notice is <em>ended</em> once what it is about holds no longer, for good: messages are then only corrected. It is
 * <em>settled</em> once nothing is left to do.
 */
public class Notice extends Entity {

    private final UUID id;
    private final NoticeKind kind;
    private final WorkItemId workItemId;
    private final UUID gateId;
    private final WorkResult result;
    private final String pullRequestUrl;
    private final Instant createdAt;
    private final List<Message> messages;
    private BudgetSpent budget;
    private boolean seenBlocked;
    private Instant remindedAt;
    private Instant escalatedAt;
    private boolean ended;
    private boolean settled;
    private String commit;
    private String author;
    private String project;
    private Integer release;
    private UUID check;

    private Notice(
            UUID id,
            NoticeKind kind,
            WorkItemId workItemId,
            UUID gateId,
            WorkResult result,
            String pullRequestUrl,
            BudgetSpent budget,
            Instant createdAt,
            boolean seenBlocked,
            Instant remindedAt,
            Instant escalatedAt,
            boolean ended,
            boolean settled,
            List<Message> messages) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.kind = Objects.requireNonNull(kind, "kind must not be null");
        this.workItemId = workItemId;
        this.gateId = gateId;
        this.result = result;
        this.pullRequestUrl = pullRequestUrl;
        this.budget = budget;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
        this.seenBlocked = seenBlocked;
        this.remindedAt = remindedAt;
        this.escalatedAt = escalatedAt;
        this.ended = ended;
        this.settled = settled;
        this.messages = new ArrayList<>(messages);
        if ((kind == NoticeKind.GATE) != (gateId != null)
                || (kind == NoticeKind.RESULT) != (result != null)
                || (kind == NoticeKind.BUDGET) != (budget != null)
                || (kind == NoticeKind.RELEASE || kind == NoticeKind.REGRESSION || kind == NoticeKind.ACTION)
                        != (workItemId == null)) {
            throw new IllegalArgumentException("What a notice is about does not fit its kind " + kind);
        }
    }

    private static Notice open(
            NoticeKind kind,
            WorkItemId workItemId,
            UUID gateId,
            WorkResult result,
            String pullRequestUrl,
            BudgetSpent budget,
            Instant now) {
        return new Notice(
                UUID.randomUUID(), kind, workItemId, gateId, result, pullRequestUrl, budget, now, false, null, null,
                false, false, List.of());
    }

    public static Notice gate(WorkItemId workItemId, UUID gateId, Instant now) {
        return open(NoticeKind.GATE, workItemId, gateId, null, null, null, now);
    }

    public static Notice blocked(WorkItemId workItemId, Instant now) {
        return open(NoticeKind.BLOCKED, workItemId, null, null, null, null, now);
    }

    public static Notice budget(WorkItemId workItemId, BudgetSpent budget, Instant now) {
        return open(NoticeKind.BUDGET, workItemId, null, null, null, budget, now);
    }

    public static Notice result(WorkItemId workItemId, WorkResult result, String pullRequestUrl, Instant now) {
        return open(NoticeKind.RESULT, workItemId, null, result, pullRequestUrl, null, now);
    }

    public static Notice brokenBranch(
            WorkItemId workItemId, String commit, String author, String commentUrl, Instant now) {
        return open(NoticeKind.BROKEN_BRANCH, workItemId, null, null, commentUrl, null, now).about(commit, author);
    }

    public static Notice release(String project, int number, Instant now) {
        return open(NoticeKind.RELEASE, null, null, null, null, null, now).of(project, number);
    }

    public static Notice regression(UUID checkId, Instant now) {
        return open(NoticeKind.REGRESSION, null, null, null, null, null, now).of(checkId);
    }

    public static Notice action(UUID incidentId, Instant now) {
        return open(NoticeKind.ACTION, null, null, null, null, null, now).of(incidentId);
    }

    /** Sets which deployment check a stored notice is about. */
    public Notice of(UUID deploymentCheck) {
        check = deploymentCheck;
        return this;
    }

    public UUID check() {
        return check;
    }

    /** Sets which release a stored notice is about. */
    public Notice of(String releaseProject, Integer number) {
        project = releaseProject;
        release = number;
        return this;
    }

    public String project() {
        return project;
    }

    public Integer release() {
        return release;
    }

    /** Sets what a stored notice about a broken branch names. */
    public Notice about(String brokenCommit, String authorLogin) {
        commit = brokenCommit;
        author = authorLogin;
        return this;
    }

    public String commit() {
        return commit;
    }

    public String author() {
        return author;
    }

    /** A notice loaded from storage. */
    public static Notice createExisting(
            UUID id,
            NoticeKind kind,
            WorkItemId workItemId,
            UUID gateId,
            WorkResult result,
            String pullRequestUrl,
            BudgetSpent budget,
            Instant createdAt,
            boolean seenBlocked,
            Instant remindedAt,
            Instant escalatedAt,
            boolean ended,
            boolean settled,
            List<Message> messages) {
        return new Notice(
                id, kind, workItemId, gateId, result, pullRequestUrl, budget, createdAt, seenBlocked, remindedAt,
                escalatedAt, ended, settled, messages);
    }

    /**
     * What two events have in common if they are about the same thing. A gate and a result have one notice for good; of
     * blocked work and of a used up budget there is one that has not ended.
     */
    public String subject() {
        return switch (kind) {
            case GATE -> "gate:" + gateId;
            case RESULT -> "result:" + workItemId.value() + ":" + result;
            case BLOCKED -> "blocked:" + workItemId.value();
            case BUDGET -> "budget:" + workItemId.value();
            case BROKEN_BRANCH -> "broken:" + workItemId.value();
            case RELEASE -> "release:" + project + "/" + release;
            case REGRESSION -> "regression:" + check;
            case ACTION -> "action:" + check;
        };
    }

    /** Whether the subject stays taken after the notice ended. */
    public boolean onlyOnce() {
        return kind == NoticeKind.GATE || toldOnce();
    }

    /** Whether its messages are sent once and never changed: it says what has happened. */
    public boolean toldOnce() {
        return kind == NoticeKind.RESULT || kind == NoticeKind.BROKEN_BRANCH || kind == NoticeKind.REGRESSION
                || kind == NoticeKind.ACTION;
    }

    /**
     * A further event about the same thing. It keeps the amounts of the budget, unless the further one is about the
     * budget of the work item and this one about that of a run.
     */
    public void join(Notice further) {
        if (kind == NoticeKind.BUDGET
                && budget.scope() == dev.asf.governance.api.BudgetScope.RUN
                && further.budget.scope() == dev.asf.governance.api.BudgetScope.WORK_ITEM) {
            budget = further.budget;
        }
    }

    /** Adds a message to be sent, unless the person has one of this kind. */
    public void plan(String user, MessageKind messageKind, Instant now) {
        if (message(user, messageKind).isEmpty()) {
            messages.add(Message.pending(user, messageKind, now));
        }
    }

    public Optional<Message> message(String user, MessageKind messageKind) {
        return messages.stream().filter(message -> message.isFor(user, messageKind)).findFirst();
    }

    /** Forgets a message that was never sent. */
    public void drop(String user, MessageKind messageKind) {
        messages.removeIf(message -> message.isFor(user, messageKind) && message.state() == MessageState.PENDING);
    }

    public void sent(String user, MessageKind messageKind, ChatRef ref, String shown, Instant now) {
        change(user, messageKind, m -> new Message(
                m.user(), m.kind(), MessageState.SENT, ref, shown, m.createdAt(), now, 0, null));
    }

    /** The sent message now says {@code shown}, or nothing will change what it says. */
    public void updated(String user, MessageKind messageKind, String shown) {
        change(user, messageKind, m -> new Message(
                m.user(), m.kind(), m.state(), m.ref(), shown, m.createdAt(), m.sentAt(), 0, null));
    }

    /** It did not work and is tried again, not before {@code notBefore}. */
    public void retryLater(String user, MessageKind messageKind, Instant notBefore) {
        change(user, messageKind, m -> new Message(
                m.user(), m.kind(), m.state(), m.ref(), m.shown(), m.createdAt(), m.sentAt(), m.attempts() + 1,
                notBefore));
    }

    public void failed(String user, MessageKind messageKind) {
        change(user, messageKind, m -> new Message(
                m.user(), m.kind(), MessageState.FAILED, null, null, m.createdAt(), null, m.attempts(), null));
    }

    private void change(String user, MessageKind messageKind, UnaryOperator<Message> change) {
        messages.replaceAll(message -> message.isFor(user, messageKind) ? change.apply(message) : message);
    }

    public void sawBlocked() {
        seenBlocked = true;
    }

    public void remind(Instant now) {
        if (remindedAt == null) {
            remindedAt = now;
        }
    }

    public void escalate(Instant now) {
        if (escalatedAt == null) {
            escalatedAt = now;
        }
    }

    public void end() {
        ended = true;
    }

    public void settle() {
        settled = true;
    }

    public UUID id() {
        return id;
    }

    public NoticeKind kind() {
        return kind;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public UUID gateId() {
        return gateId;
    }

    public WorkResult result() {
        return result;
    }

    public String pullRequestUrl() {
        return pullRequestUrl;
    }

    public BudgetSpent budget() {
        return budget;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public boolean seenBlocked() {
        return seenBlocked;
    }

    public Instant remindedAt() {
        return remindedAt;
    }

    public Instant escalatedAt() {
        return escalatedAt;
    }

    public boolean ended() {
        return ended;
    }

    public boolean settled() {
        return settled;
    }

    /** Oldest first. */
    public List<Message> messages() {
        return List.copyOf(messages);
    }
}
