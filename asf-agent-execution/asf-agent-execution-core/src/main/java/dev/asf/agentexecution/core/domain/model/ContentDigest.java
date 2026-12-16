package dev.asf.agentexecution.core.domain.model;

import java.util.Objects;

/** Stands for content that is not kept: its size in bytes and its SHA-256, in hex. */
public record ContentDigest(long size, String sha256) {

    public ContentDigest {
        Objects.requireNonNull(sha256, "sha256 must not be null");
        if (size < 0) {
            throw new IllegalArgumentException("A size cannot be negative: " + size);
        }
    }
}
