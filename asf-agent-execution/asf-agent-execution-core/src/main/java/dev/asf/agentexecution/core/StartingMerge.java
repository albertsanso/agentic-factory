package dev.asf.agentexecution.core;

import dev.asf.platform.kernel.Patch;

/**
 * What a sandbox merges into its starting change: {@code theirs}, the change of a task, and {@code ancestor}, the state
 * that both came from.
 */
public record StartingMerge(Patch ancestor, Patch theirs) {}
