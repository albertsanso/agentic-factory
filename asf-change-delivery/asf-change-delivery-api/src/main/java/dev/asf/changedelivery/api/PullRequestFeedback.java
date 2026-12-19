package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.UUID;

/**
 * The open pull request of the work item sent feedback back. {@code runId} is the delivered run that the work item
 * waits for, so that late and repeated events are ignored; {@code feedbackId} names this piece of feedback. The
 * {@code text} is data from the platform: the words of people and output of machines, cut to a size limit.
 * {@code countsAsRound} is true for failed checks without a review.
 */
public record PullRequestFeedback(
        WorkItemId workItemId,
        RunId runId,
        UUID feedbackId,
        List<FeedbackKind> kinds,
        String text,
        boolean countsAsRound)
        implements DomainEvent {}
