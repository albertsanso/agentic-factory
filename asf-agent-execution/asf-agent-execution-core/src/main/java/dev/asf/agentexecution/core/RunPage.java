package dev.asf.agentexecution.core;

import java.util.List;

/** {@code next} asks for the runs after these, and is null after the last. */
public record RunPage(List<RunSummary> runs, String next) {}
