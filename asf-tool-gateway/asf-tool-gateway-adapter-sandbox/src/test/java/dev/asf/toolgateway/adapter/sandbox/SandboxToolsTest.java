package dev.asf.toolgateway.adapter.sandbox;

import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.platform.kernel.RunId;
import dev.asf.toolgateway.core.domain.model.ToolResult;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SandboxToolsTest {

    private final FakeSandbox sandbox = new FakeSandbox();
    private boolean opened;

    @Test
    void createsTheSandboxOnlyOnTheFirstCall() {
        call("run_command", Map.of("command", "ls"));
        call("run_command", Map.of("command", "ls"));

        assertEquals(1, sandbox.created);
    }

    @Test
    void editsTextThatOccursOnce() {
        sandbox.file = "one two three";

        assertFalse(call("edit_file", edit("two", "2")).error());

        assertEquals("one 2 three", sandbox.file);
    }

    @Test
    void refusesAnAmbiguousOrMissingEdit() {
        sandbox.file = "aaa";

        assertTrue(call("edit_file", edit("aa", "b")).error());
        assertTrue(call("edit_file", edit("x", "b")).error());

        assertEquals("aaa", sandbox.file);
    }

    @Test
    void tellsTheAgentAboutARejectedRequestButNotAboutALostSandbox() {
        sandbox.failure = new SandboxException(SandboxException.Reason.REJECTED, "Repository 'x' is not configured");
        assertEquals(
                ToolResult.error("Repository 'x' is not configured"), call("run_command", Map.of("command", "ls")));

        sandbox.failure = new SandboxException(SandboxException.Reason.LOST, "gone");
        assertThrows(SandboxException.class, () -> call("run_command", Map.of("command", "ls")));
    }

    private static Map<String, Object> edit(String oldText, String newText) {
        return Map.of("path", "a.txt", "old_text", oldText, "new_text", newText);
    }

    private ToolResult call(String name, Map<String, Object> arguments) {
        var runs = new RunAccess() {
            @Override
            public Optional<RunGrant> find(String token) {
                return Optional.empty();
            }

            @Override
            public boolean openWorkspace(RunId runId, int attempt) {
                return !opened;
            }
        };
        var grant = new RunGrant(new RunId(new UUID(0, 1)), 1, "coder", "demo", null, opened, List.of(), 500, List.of());
        try {
            return new SandboxTools(new Workspace(runs, sandbox))
                    .all().stream()
                            .filter(t -> t.definition().name().equals(name))
                            .findFirst()
                            .orElseThrow()
                            .call(grant, arguments);
        } finally {
            opened = true;
        }
    }

    private static class FakeSandbox implements SandboxApi {

        int created;
        String file = "";
        SandboxException failure;

        @Override
        public void create(SandboxSpec spec) {
            created++;
        }

        @Override
        public CommandResult run(SandboxId id, Command command) {
            if (failure != null) {
                throw failure;
            }
            if (command.stdin() != null) {
                file = command.stdin();
            }
            return new CommandResult(0, file, "", false, false);
        }

        @Override
        public Optional<ChangeSet> changes(SandboxId id) {
            return Optional.empty();
        }

        @Override
        public List<String> repositories() {
            throw new UnsupportedOperationException();
        }

        @Override
        public void destroy(SandboxId id) {}
    }
}
