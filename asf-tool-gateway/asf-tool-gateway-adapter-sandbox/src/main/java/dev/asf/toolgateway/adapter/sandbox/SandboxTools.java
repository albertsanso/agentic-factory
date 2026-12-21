package dev.asf.toolgateway.adapter.sandbox;

import dev.asf.agentexecution.api.EgressRequestReport;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.EgressRequest;
import dev.asf.execution.api.SandboxException;
import dev.asf.toolgateway.core.domain.model.ToolDefinition;
import dev.asf.toolgateway.core.domain.model.ToolResult;
import dev.asf.toolgateway.core.domain.port.Tool;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/** File and command tools. The container is the security boundary, so paths need no checks here. */
public final class SandboxTools {

    private static final int MAX_READ_BYTES = 60_000;
    private static final int MAX_COMMAND_OUTPUT_BYTES = 30_000;
    private static final int MAX_EDIT_BYTES = 1_000_000;
    private static final Duration FILE_TIMEOUT = Duration.ofSeconds(30);

    private final Workspace workspace;

    public SandboxTools(Workspace workspace) {
        this.workspace = workspace;
    }

    public List<Tool> all() {
        return List.of(
                tool(
                        "read_file",
                        "Reads a text file of the repository. Returns at most 60 KB; use start_line and line_count"
                                + " for a part of a larger file.",
                        Map.of(
                                "path", string("Path relative to the repository root"),
                                "start_line", integer("First line to return, from 1. Default 1", 1, 10_000_000),
                                "line_count", integer("Number of lines. Default 2000", 1, 100_000)),
                        List.of("path"),
                        this::readFile),
                tool(
                        "write_file",
                        "Creates a file or replaces all of its content. Missing directories are created. To change"
                                + " part of an existing file, use edit_file.",
                        Map.of(
                                "path", string("Path relative to the repository root"),
                                "content", string("The complete content of the file")),
                        List.of("path", "content"),
                        this::writeFile),
                tool(
                        "edit_file",
                        "Replaces one piece of text in a file. old_text must match exactly, including whitespace,"
                                + " and occur only once; include more surrounding lines if it does not.",
                        Map.of(
                                "path", string("Path relative to the repository root"),
                                "old_text", string("The text to replace"),
                                "new_text", string("The text to put in its place; empty to delete old_text")),
                        List.of("path", "old_text", "new_text"),
                        this::editFile),
                tool(
                        "run_command",
                        "Runs a shell command in the repository root and returns its exit code and output. Use it"
                                + " to list and search files, inspect Git history, build and run tests. Without an"
                                + " allow-list for the repository there is no network access, and with one only the"
                                + " listed hosts can be reached, through the proxy that the environment names. Each call starts a new shell, so a cd or export does not carry"
                                + " over. Long output is cut in the middle.",
                        Map.of(
                                "command", string("Command line for sh"),
                                "timeout_seconds", integer("Time limit. Default 120", 1, 600)),
                        List.of("command"),
                        this::runCommand));
    }

    private ToolResult readFile(RunGrant grant, Map<String, Object> arguments) {
        int start = number(arguments, "start_line", 1);
        long end = (long) start + number(arguments, "line_count", 2000) - 1;
        var result = workspace.run(
                grant,
                new Command(
                        List.of("sed", "-n", "%d,%dp".formatted(start, end), path(arguments)),
                        null,
                        FILE_TIMEOUT,
                        MAX_READ_BYTES));
        return with(result.exitCode() == 0 ? ToolResult.ok(result.stdout()) : ToolResult.error(result.stderr()), result);
    }

    private ToolResult writeFile(RunGrant grant, Map<String, Object> arguments) {
        return write(grant, path(arguments), (String) arguments.get("content"));
    }

    private ToolResult editFile(RunGrant grant, Map<String, Object> arguments) {
        var path = path(arguments);
        var oldText = (String) arguments.get("old_text");
        if (oldText.isEmpty()) {
            return ToolResult.error("old_text must not be empty");
        }
        var read = workspace.run(grant, new Command(List.of("cat", path), null, FILE_TIMEOUT, MAX_EDIT_BYTES));
        if (read.exitCode() != 0) {
            return with(ToolResult.error(read.stderr()), read);
        }
        var content = read.stdout();
        if (read.truncated() || content.indexOf('\uFFFD') >= 0) {
            return with(ToolResult.error("Only UTF-8 text files up to 1 MB can be edited"), read);
        }
        int at = content.indexOf(oldText);
        if (at < 0) {
            return with(ToolResult.error("old_text was not found in the file"), read);
        }
        if (content.indexOf(oldText, at + 1) >= 0) {
            return with(ToolResult.error("old_text occurs more than once; include more surrounding lines"), read);
        }
        var written = write(
                grant,
                path,
                content.substring(0, at) + arguments.get("new_text") + content.substring(at + oldText.length()));
        var both = new java.util.ArrayList<>(read.egress().stream().map(SandboxTools::report).toList());
        both.addAll(written.egress());
        return written.withEgress(both);
    }

    private ToolResult write(RunGrant grant, String path, String content) {
        var script = "mkdir -p \"$(dirname \"$1\")\" && cat > \"$1\"";
        var result = workspace.run(
                grant, new Command(List.of("sh", "-c", script, "sh", path), content, FILE_TIMEOUT, MAX_READ_BYTES));
        return with(result.exitCode() == 0 ? ToolResult.ok("Done") : ToolResult.error(result.stderr()), result);
    }

    private ToolResult runCommand(RunGrant grant, Map<String, Object> arguments) {
        var timeout = Duration.ofSeconds(number(arguments, "timeout_seconds", 120));
        var script = "exec 2>&1\n" + arguments.get("command");
        var result = workspace.run(
                grant, new Command(List.of("sh", "-c", script), null, timeout, MAX_COMMAND_OUTPUT_BYTES));
        var status = result.timedOut() ? "Stopped after the time limit" : "Exit code " + result.exitCode();
        return with(ToolResult.ok(status + "\n" + result.stdout() + result.stderr()), result);
    }

    /** The requests that left the sandbox while the command ran go to the ledger, not to the agent. */
    private static ToolResult with(ToolResult result, CommandResult command) {
        return result.withEgress(command.egress().stream().map(SandboxTools::report).toList());
    }

    private static EgressRequestReport report(EgressRequest request) {
        return new EgressRequestReport(
                request.sequence(), request.time(), request.host(), request.port(), request.decision(), request.reason());
    }

    /** Keeps a path that starts with "-" from being read as an option. */
    private static String path(Map<String, Object> arguments) {
        var path = (String) arguments.get("path");
        return path.startsWith("/") ? path : "./" + path;
    }

    private static int number(Map<String, Object> arguments, String name, int defaultValue) {
        return arguments.get(name) instanceof Number n ? n.intValue() : defaultValue;
    }

    private static Map<String, Object> string(String description) {
        return Map.of("type", "string", "description", description);
    }

    private static Map<String, Object> integer(String description, int minimum, int maximum) {
        return Map.of("type", "integer", "description", description, "minimum", minimum, "maximum", maximum);
    }

    private static Tool tool(
            String name,
            String description,
            Map<String, Object> properties,
            List<String> required,
            BiFunction<RunGrant, Map<String, Object>, ToolResult> body) {
        var definition = new ToolDefinition(
                name,
                description,
                Map.of(
                        "type", "object",
                        "properties", properties,
                        "required", required,
                        "additionalProperties", false));
        return new Tool() {
            @Override
            public ToolDefinition definition() {
                return definition;
            }

            @Override
            public ToolResult call(RunGrant grant, Map<String, Object> arguments) {
                try {
                    return body.apply(grant, arguments);
                } catch (SandboxException e) {
                    if (e.reason() == SandboxException.Reason.REJECTED) {
                        return ToolResult.error(e.getMessage());
                    }
                    throw e;
                }
            }
        };
    }
}
