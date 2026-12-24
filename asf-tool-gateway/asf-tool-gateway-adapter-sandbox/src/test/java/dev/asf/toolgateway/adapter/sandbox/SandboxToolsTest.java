package dev.asf.toolgateway.adapter.sandbox;

import dev.asf.platform.kernel.Patch;
import dev.asf.agentexecution.api.ChangeReference;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.CodeMerge;
import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.api.RunNotHeldException;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxMerge;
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
    /** How often the gateway asked for the content of the starting change set. */
    private int fetches;
    private int mergeFetches;
    private ChangeReference start;
    private boolean refused;

    @Test
    void createsTheSandboxOnlyOnTheFirstCall() {
        call("run_command", Map.of("command", "ls"));
        call("run_command", Map.of("command", "ls"));

        assertEquals(1, sandbox.created);
    }

    @Test
    void fetchesTheStartingChangeSetOnceAndOpensTheSandboxWithIt() {
        start = new ChangeReference("abc", "f".repeat(64), true);

        call("run_command", Map.of("command", "ls"));
        call("run_command", Map.of("command", "ls"));
        call("run_command", Map.of("command", "ls"));

        assertEquals(1, fetches);
        assertEquals(1, sandbox.created);
        assertEquals(new ChangeSet("abc", Patch.of("diff".getBytes()), true), sandbox.created().start());
        assertEquals(0, mergeFetches);
        assertEquals(null, sandbox.created().merge());
    }

    @Test
    void opensTheSandboxOfARunThatResolvesAConflictWithTheMergeAndTheGrantHoldsNoneOfIt() {
        start = new ChangeReference("abc", "f".repeat(64), false, true);

        call("run_command", Map.of("command", "ls"));
        call("run_command", Map.of("command", "ls"));

        assertEquals(1, fetches);
        assertEquals(1, mergeFetches);
        assertEquals(
                new SandboxMerge(Patch.of("ancestor".getBytes()), Patch.of("theirs".getBytes())),
                sandbox.created().merge());
        assertFalse(start.toString().contains("theirs"));
    }

    @Test
    void carriesTheRequestsThatLeftTheSandboxInTheResultOfEveryTool() {
        sandbox.egress = List.of(new dev.asf.execution.api.EgressRequest(
                1, java.time.Instant.EPOCH, "registry.test", 443, "ALLOWED", "LISTED"));

        var result = call("run_command", Map.of("command", "curl https://registry.test"));

        assertEquals(1, result.egress().size());
        assertEquals("registry.test", result.egress().getFirst().host());
        assertFalse(result.text().contains("registry.test"));
    }

    @Test
    void fetchesNothingForARunThatStartsFromTheRepository() {
        call("run_command", Map.of("command", "ls"));

        assertEquals(0, fetches);
        assertEquals(1, sandbox.created);
        assertEquals(null, sandbox.created().start());
    }

    @Test
    void treatsARefusedTokenAsALostRun() {
        start = new ChangeReference("abc", "f".repeat(64), false);
        refused = true;

        assertThrows(SandboxException.class, () -> call("run_command", Map.of("command", "ls")));

        assertEquals(0, sandbox.created);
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

            @Override
            public Optional<CodeMerge> startingMerge(String token, RunId runId, int attempt) {
                mergeFetches++;
                return Optional.of(new CodeMerge(Patch.of("ancestor".getBytes()), Patch.of("theirs".getBytes())));
            }

            @Override
            public Optional<CodeChange> startingChange(String token, RunId runId, int attempt) {
                fetches++;
                if (refused) {
                    throw new RunNotHeldException("not held");
                }
                return Optional.of(new CodeChange("abc", Patch.of("diff".getBytes()), start.threeWay()));
            }
        };
        var grant = new RunGrant(
                new RunId(new UUID(0, 1)), 1, "coder", "demo", start, opened, List.of(), 500, List.of(), 0, "token");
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
        private SandboxSpec spec;
        String file = "";
        SandboxException failure;

        SandboxSpec created() {
            return spec;
        }

        @Override
        public void create(SandboxSpec spec) {
            created++;
            this.spec = spec;
        }

        @Override
        public CommandResult run(SandboxId id, Command command) {
            if (failure != null) {
                throw failure;
            }
            if (command.stdin() != null) {
                file = command.stdin();
            }
            return new CommandResult(0, file, "", false, false, egress);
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
        public java.util.List<dev.asf.execution.api.EgressRequest> egress(SandboxId id) {
            return java.util.List.of();
        }

        @Override
        public void destroy(SandboxId id) {}

        java.util.List<dev.asf.execution.api.EgressRequest> egress = java.util.List.of();
    }
}
