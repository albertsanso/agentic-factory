package dev.asf.agentexecution.core;

import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.PatchReader;
import java.util.List;
import java.util.regex.Pattern;

/** Finds conflicts that an agent was to resolve and left in the files. */
public final class ConflictMarkers {

    /** Not the line between the sides: a heading of Markdown looks the same. */
    private static final Pattern MARKER = Pattern.compile("(<{7}|>{7}|\\|{7})( .*)?\r?", Pattern.DOTALL);

    private ConflictMarkers() {}

    /** Those of {@code files} in which lines that {@code patch} adds hold markers. */
    public static List<String> left(Patch patch, List<String> files) {
        return PatchReader.read(patch).orElse(List.of()).stream()
                .filter(file -> files.contains(file.path()))
                .filter(file -> file.added().stream().anyMatch(line -> MARKER.matcher(line.text()).matches()))
                .map(file -> file.path())
                .toList();
    }
}
