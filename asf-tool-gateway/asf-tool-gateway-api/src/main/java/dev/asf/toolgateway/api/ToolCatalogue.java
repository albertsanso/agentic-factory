package dev.asf.toolgateway.api;

import java.util.Map;
import java.util.Set;

/**
 * The tools that agents can be given, with the names of their arguments. Agent definitions are checked against
 * this when they are published, and the tool gateway does not start if the tools it implements differ from it.
 */
public final class ToolCatalogue {

    /** The names of the arguments of each tool, by the name of the tool. */
    public static final Map<String, Set<String>> ARGUMENTS = Map.of(
            "read_file", Set.of("path", "start_line", "line_count"),
            "write_file", Set.of("path", "content"),
            "edit_file", Set.of("path", "old_text", "new_text"),
            "run_command", Set.of("command", "timeout_seconds"));

    private ToolCatalogue() {}
}
