package dev.asf.governance.core.domain.model;

import java.util.Objects;

/**
 * What a change does to one file. {@code ordinary} is false for what is not a normal file, such as a symbolic
 * link or a submodule.
 */
public record ChangedFile(
        String path, boolean deleted, boolean binary, boolean ordinary, int addedLines, int removedLines) {

    public ChangedFile {
        Objects.requireNonNull(path, "path must not be null");
    }
}
