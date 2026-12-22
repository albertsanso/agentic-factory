package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import java.util.List;

/**
 * Which parts of which commit one attempt of a run was given, without their content. {@code estimatedTokens} is
 * the size of the pack as it was sent. {@code reason} says why there is no pack and is null if there is one; then
 * {@code commit} may be null too.
 */
public record ContextPackReport(
        RunId runId, int attempt, String commit, int estimatedTokens, List<Part> parts, String reason) {

    public ContextPackReport {
        parts = parts == null ? List.of() : List.copyOf(parts);
    }

    /**
     * One file, or the map, that was relevant. {@code rank} is 1 for the standards of the root, 2 for those of a
     * directory, 3 for the map and 4 for a decision record; {@code size} and {@code sha256} are of the content in
     * the repository, for the map of its text.
     */
    public record Part(String path, int rank, long size, String sha256, Inclusion inclusion) {}

    public enum Inclusion {
        INCLUDED,
        CUT,
        LEFT_OUT
    }
}
