package dev.asf.governance.core.domain.model;

import dev.asf.platform.kernel.ChangedFile;
import java.util.Objects;

/**
 * What an assessment keeps of one file of a change: enough to judge it again by other rules, and none of its lines.
 * {@code ordinary} is false for what is not a normal file, such as a symbolic link or a submodule.
 */
public record AssessedFile(
        String path, boolean deleted, boolean binary, boolean ordinary, int addedLines, int removedLines) {

    public AssessedFile {
        Objects.requireNonNull(path, "path must not be null");
    }

    public static AssessedFile of(ChangedFile file) {
        return new AssessedFile(
                file.path(), file.deleted(), file.binary(), file.ordinary(), file.addedLines(), file.removedLines());
    }
}
