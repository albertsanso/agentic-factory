package dev.asf.execution.api;

import dev.asf.platform.kernel.Patch;

/**
 * What a sandbox merges into the state it starts with. All three are whole changes since the same base commit:
 * {@code ancestor} is the state that both sides started from, empty for the base commit itself, and {@code theirs} the
 * change that is merged in.
 */
public record SandboxMerge(Patch ancestor, Patch theirs) {}
