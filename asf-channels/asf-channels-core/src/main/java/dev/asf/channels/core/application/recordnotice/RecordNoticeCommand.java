package dev.asf.channels.core.application.recordnotice;

import dev.asf.channels.core.domain.model.BudgetSpent;
import dev.asf.channels.core.domain.model.NoticeKind;
import dev.asf.channels.core.domain.model.WorkResult;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** The event {@code eventId} says that there is something to tell. Repeating it changes nothing. */
public class RecordNoticeCommand extends DomainCommand {

    private final UUID eventId;
    private final NoticeKind kind;
    private final WorkItemId workItemId;
    private final UUID gateId;
    private final WorkResult result;
    private final String pullRequestUrl;
    private final BudgetSpent budget;
    private final String actor;

    private RecordNoticeCommand(
            UUID eventId,
            NoticeKind kind,
            WorkItemId workItemId,
            UUID gateId,
            WorkResult result,
            String pullRequestUrl,
            BudgetSpent budget,
            String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.eventId = eventId;
        this.kind = kind;
        this.workItemId = workItemId;
        this.gateId = gateId;
        this.result = result;
        this.pullRequestUrl = pullRequestUrl;
        this.budget = budget;
        this.actor = actor;
    }

    public static RecordNoticeCommand gate(UUID eventId, WorkItemId workItemId, UUID gateId) {
        return new RecordNoticeCommand(eventId, NoticeKind.GATE, workItemId, gateId, null, null, null, null);
    }

    public static RecordNoticeCommand blocked(UUID eventId, WorkItemId workItemId) {
        return new RecordNoticeCommand(eventId, NoticeKind.BLOCKED, workItemId, null, null, null, null, null);
    }

    public static RecordNoticeCommand budget(UUID eventId, WorkItemId workItemId, BudgetSpent budget) {
        return new RecordNoticeCommand(eventId, NoticeKind.BUDGET, workItemId, null, null, null, budget, null);
    }

    /** {@code pullRequestUrl} may be null. */
    public static RecordNoticeCommand result(
            UUID eventId, WorkItemId workItemId, WorkResult result, String pullRequestUrl) {
        return new RecordNoticeCommand(
                eventId, NoticeKind.RESULT, workItemId, null, result, pullRequestUrl, null, null);
    }

    /** The diagnosis of a broken base branch is posted at {@code url}; {@code author} may be null. */
    public static RecordNoticeCommand brokenBranch(
            UUID eventId, WorkItemId workItemId, String commit, String author, String url) {
        var command = new RecordNoticeCommand(
                eventId, NoticeKind.BROKEN_BRANCH, workItemId, null, null, url, null, null);
        command.commit = commit;
        command.author = author;
        return command;
    }

    private String commit;
    private String author;

    public String commit() {
        return commit;
    }

    public String author() {
        return author;
    }

    /** {@code actor} cancelled the work; its requester is not told about what they did themselves. */
    public static RecordNoticeCommand cancelled(UUID eventId, WorkItemId workItemId, String actor) {
        return new RecordNoticeCommand(
                eventId, NoticeKind.RESULT, workItemId, null, WorkResult.CANCELLED, null, null, actor);
    }

    public static RecordNoticeCommand release(UUID eventId, String project, int number) {
        var command = new RecordNoticeCommand(eventId, NoticeKind.RELEASE, null, null, null, null, null, null);
        command.project = project;
        command.number = number;
        return command;
    }

    private String project;
    private int number;

    public static RecordNoticeCommand regression(UUID eventId, UUID checkId) {
        var command = new RecordNoticeCommand(eventId, NoticeKind.REGRESSION, null, null, null, null, null, null);
        command.checkId = checkId;
        return command;
    }

    /** {@code incidentId} is kept where a regression keeps its check. */
    public static RecordNoticeCommand action(UUID eventId, UUID incidentId) {
        var command = new RecordNoticeCommand(eventId, NoticeKind.ACTION, null, null, null, null, null, null);
        command.checkId = incidentId;
        return command;
    }

    private UUID checkId;

    public UUID checkId() {
        return checkId;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public UUID eventId() {
        return eventId;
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

    public String actor() {
        return actor;
    }
}
