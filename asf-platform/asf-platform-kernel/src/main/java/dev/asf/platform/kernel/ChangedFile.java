package dev.asf.platform.kernel;

import java.util.List;
import java.util.Objects;

/**
 * What a change does to one file. {@code ordinary} is false for what is not a normal file, such as a symbolic
 * link or a submodule; {@code created} is true if the change makes the file. {@code added} holds the lines that the change adds, numbered in the file as the change leaves
 * it, and {@code removed} those that it removes, numbered in the file as it was.
 */
public record ChangedFile(
        String path,
        boolean deleted,
        boolean created,
        boolean binary,
        boolean ordinary,
        List<Line> added,
        List<Line> removed) {

    public ChangedFile {
        Objects.requireNonNull(path, "path must not be null");
        added = List.copyOf(added);
        removed = List.copyOf(removed);
    }

    public int addedLines() {
        return added.size();
    }

    public int removedLines() {
        return removed.size();
    }

    /** {@code text} has one character for each byte of the file (ISO 8859-1), without the line end of the patch. */
    public record Line(int number, String text) {}
}
