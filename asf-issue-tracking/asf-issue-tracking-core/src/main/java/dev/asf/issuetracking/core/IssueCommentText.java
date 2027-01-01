package dev.asf.issuetracking.core;

import dev.asf.issuetracking.core.CommentContent.End;
import dev.asf.issuetracking.core.CommentContent.ProgressNote;
import dev.asf.issuetracking.core.CommentContent.PullRequestNote;
import dev.asf.issuetracking.core.CommentContent.Question;
import dev.asf.issuetracking.core.CommentContent.SpecificationNote;
import dev.asf.platform.kernel.WorkItemId;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Writes every comment. The words of an agent are in a fence, in which the tracker makes no mention, reference or
 * image. Neither costs nor findings are written.
 */
public final class IssueCommentText {

    public static final int MAX_QUESTION = 10_000;

    private static final Pattern BACKTICKS = Pattern.compile("`+");

    private final PortalAddress portal;

    public IssueCommentText(PortalAddress portal) {
        this.portal = portal;
    }

    public String write(CommentContent content) {
        return switch (content) {
            case ProgressNote note -> progress(note);
            case Question question -> question(question);
            case SpecificationNote note -> note.waits()
                    ? "@" + note.requester() + " The specification of this work waits for your approval: "
                            + link(note.workItem()) + "\n\nIt is approved there. No comment here approves it."
                    : "The specification of " + link(note.workItem()) + " does not wait for approval any more.";
            case PullRequestNote note -> "The pull request of this work is open: " + note.url();
            case End end -> end.cancelled()
                    ? "The work " + link(end.workItem()) + " was cancelled. This issue stays open."
                    : "The work " + link(end.workItem()) + " ended without a merge. This issue stays open.";
        };
    }

    private String progress(ProgressNote note) {
        var text = new StringBuilder("**Factory:** ");
        text.append(switch (note.progress()) {
            case WAITS -> "this work waits until other work of this repository has ended.";
            case REFUSED -> refusal(note);
            case WITHDRAWN -> "this work does not start: the label was removed, or the issue closed.";
            case STARTING -> "the work has started.";
            case WORKING -> "the work is in progress.";
            case BLOCKED -> "the work is blocked and needs a person.";
            case PAUSED -> "the work is paused.";
            case AWAITS_APPROVAL -> "the work waits for an approval.";
            case DELIVERING -> "the change is being delivered.";
            case IN_REVIEW -> "the pull request is in review.";
            case MERGED -> "the change was merged.";
            case DONE -> "the work ended without a merge.";
            case CANCELLED -> "the work was cancelled.";
        });
        if (note.stage() != null) {
            text.append("\n\nStage: `").append(note.stage().replace("`", "'")).append('`');
        }
        if (note.workItem() != null) {
            text.append("\n\nWork item: ").append(link(note.workItem()));
        }
        if (note.pullRequest() != null) {
            text.append("\n\nPull request: ").append(note.pullRequest());
        }
        if (!note.similar().isEmpty()) {
            text.append("\n\nOpen work that seems to ask for the same: ")
                    .append(note.similar().stream().map(this::link).collect(Collectors.joining(", ")));
        }
        return text.toString();
    }

    private String refusal(ProgressNote note) {
        return switch (note.refusal()) {
            case NOT_ALLOWED -> "your account may not start work here, so nothing started.";
            case ITERATION_REQUIRED -> "nothing started. This project accepts work outside an iteration only with a "
                    + "reason why it cannot wait, which you can give here: " + portal.newIntent();
            case EDITED -> "nothing started, as the issue was changed after the label was set. Remove the label and "
                    + "set it again.";
        };
    }

    private String question(Question question) {
        var quoted = question.question() == null ? "" : question.question();
        if (quoted.length() > MAX_QUESTION) {
            var keep = MAX_QUESTION;
            // Not in the middle of a surrogate pair.
            if (Character.isHighSurrogate(quoted.charAt(keep - 1))) {
                keep--;
            }
            quoted = quoted.substring(0, keep) + "\n[cut; the work item shows all of it]";
        }
        var text = new StringBuilder();
        switch (question.state()) {
            case OPEN, EDITED -> text.append('@').append(question.requester()).append(" The work needs an answer.");
            case ANSWERED -> text.append("This question was answered.");
            case CLOSED -> text.append("This question is closed.");
        }
        text.append("\n\nWritten by an agent:\n").append(fenced(quoted));
        if (question.state() == CommentContent.QuestionState.EDITED) {
            text.append("\n\nYour last comment was edited, so it was not taken. Write a new comment.");
        }
        if (question.state() == CommentContent.QuestionState.OPEN
                || question.state() == CommentContent.QuestionState.EDITED) {
            text.append("\n\nYour next comment in this issue is the answer. If a budget is used up, or something else "
                    + "only an operator can change, ask an operator first.");
        }
        return text.append("\n\nWork item: ").append(link(question.workItem())).toString();
    }

    private String link(WorkItemId workItem) {
        return "[" + workItem + "](" + portal.of(workItem) + ")";
    }

    /** Its fence is longer than any run of backticks in the text. */
    private static String fenced(String content) {
        var longest = 0;
        var matcher = BACKTICKS.matcher(content);
        while (matcher.find()) {
            longest = Math.max(longest, matcher.group().length());
        }
        var fence = "`".repeat(Math.max(3, longest + 1));
        return fence + "\n" + content + "\n" + fence;
    }
}
