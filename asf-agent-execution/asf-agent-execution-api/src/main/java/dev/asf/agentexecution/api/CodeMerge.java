package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.Patch;

/**
 * What a run that resolves a conflict merges into the change that it starts from: {@code theirs}, the change of a task,
 * and {@code ancestor}, the state that both came from. Both are whole changes since the base commit of the start.
 */
public record CodeMerge(Patch ancestor, Patch theirs) {}
