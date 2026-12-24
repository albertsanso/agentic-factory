package dev.asf.workmanagement.core;

import java.util.List;

/**
 * The requirements of a project in the order of its backlog. {@code writable} says whether the reader may write
 * requirements, and {@code reason} why the project has none, or is null.
 */
public record BacklogView(List<RequirementSummary> requirements, boolean writable, String reason) {}
