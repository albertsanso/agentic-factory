package dev.asf.execution.core.domain.model;

import dev.asf.platform.kernel.Patch;

/**
 * What is merged into the state that a sandbox starts with. Both are whole changes since the base commit of that state:
 * {@code ancestor} is what the two sides have in common, and {@code theirs} is merged in.
 */
public record Merge(Patch ancestor, Patch theirs) {}
