package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;

/** A work item that asked for a change, so not for the review of a pull request. {@code title} is its first line. */
public record ChangeWork(WorkItemId id, String title, String project, String repository, Instant receivedAt) {}
