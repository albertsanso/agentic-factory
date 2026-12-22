package dev.asf.agentexecution.core.domain.model;

import java.util.Objects;

/** One relevant file, or the map, of a context pack. */
public record ContextPart(String path, int rank, long size, String sha256, ContextInclusion inclusion) {

    public ContextPart {
        Objects.requireNonNull(path, "path must not be null");
        Objects.requireNonNull(sha256, "sha256 must not be null");
        Objects.requireNonNull(inclusion, "inclusion must not be null");
    }
}
