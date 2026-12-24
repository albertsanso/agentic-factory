package dev.asf.changedelivery.github;

import dev.asf.changedelivery.core.domain.port.Workspace.Agreed;
import dev.asf.changedelivery.core.domain.port.Workspace.Conflict;
import dev.asf.changedelivery.core.domain.port.Workspace.Part;
import java.util.ArrayList;
import java.util.List;

/** Reads a file that Git merged with conflicts in the style {@code diff3}. */
final class MergedFile {

    /** The length of the markers. */
    static final int MARKER = 40;

    private static final String BRANCH = "<".repeat(MARKER) + " ";
    private static final String ANCESTOR = "|".repeat(MARKER) + " ";
    private static final String BASE = "=".repeat(MARKER);
    private static final String END = ">".repeat(MARKER) + " ";

    private MergedFile() {}

    /** The parts of the file in their order, or null if it has no conflicts between lines. */
    static List<Part> parts(String content) {
        var parts = new ArrayList<Part>();
        var agreed = new ArrayList<String>();
        var branch = new ArrayList<String>();
        var ancestor = new ArrayList<String>();
        var base = new ArrayList<String>();
        var current = agreed;
        var conflicts = false;
        for (var line : lines(content)) {
            if (current == agreed && line.startsWith(BRANCH)) {
                if (!agreed.isEmpty()) {
                    parts.add(new Agreed(List.copyOf(agreed)));
                    agreed.clear();
                }
                conflicts = true;
                current = branch;
            } else if (current == branch && line.startsWith(ANCESTOR)) {
                current = ancestor;
            } else if (current == ancestor && line.stripTrailing().equals(BASE)) {
                current = base;
            } else if (current == base && line.startsWith(END)) {
                parts.add(new Conflict(List.copyOf(branch), List.copyOf(ancestor), List.copyOf(base)));
                branch.clear();
                ancestor.clear();
                base.clear();
                current = agreed;
            } else {
                current.add(line);
            }
        }
        if (!agreed.isEmpty()) {
            parts.add(new Agreed(List.copyOf(agreed)));
        }
        return conflicts ? parts : null;
    }

    /** The lines without their ends. Whether the last one has an end makes no difference. */
    static List<String> lines(String content) {
        if (content.isEmpty()) {
            return List.of();
        }
        return List.of((content.endsWith("\n") ? content.substring(0, content.length() - 1) : content).split("\n", -1));
    }
}
