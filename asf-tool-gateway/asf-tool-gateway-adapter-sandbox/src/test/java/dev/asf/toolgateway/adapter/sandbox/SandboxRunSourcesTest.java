package dev.asf.toolgateway.adapter.sandbox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.EgressRequest;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.platform.kernel.RunId;
import dev.asf.toolgateway.core.ContextUnreadableException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** How the failures of a sandbox reach the caller. */
class SandboxRunSourcesTest {

    private RuntimeException createFailure;
    private RuntimeException runFailure;
    private CommandResult result = new CommandResult(0, "abc\n", "", false, false, List.of());
    private int created;

    private String commit(boolean opened, Duration timeLimit) {
        var grant = new RunGrant(
                new RunId(new UUID(0, 1)), 1, "coder", "demo", null, opened, List.of(), 500, List.of(), 1_000, "t");
        return new SandboxRunSources(new Workspace(access(), sandboxes()), timeLimit).open(grant).commit();
    }

    private String commit() {
        return commit(false, Duration.ofSeconds(30));
    }

    @Test
    void createsTheSandboxOnceForARunThatHasNone() {
        assertEquals("abc", commit());
        assertEquals(1, created);

        commit(true, Duration.ofSeconds(30));
        assertEquals(1, created);
    }

    @Test
    void makesARejectedSandboxAReasonToGoOnWithoutAPack() {
        createFailure = new SandboxException(Reason.REJECTED, "Repository 'demo' is not configured");

        assertEquals(
                "Repository 'demo' is not configured",
                assertThrows(ContextUnreadableException.class, this::commit).getMessage());
    }

    @Test
    void passesOnThatTheSandboxIsLostOrOutOfReach() {
        for (var reason : List.of(Reason.UNAVAILABLE, Reason.LOST)) {
            createFailure = new SandboxException(reason, "gone");
            runFailure = null;
            assertEquals(reason, assertThrows(SandboxException.class, this::commit).reason());

            createFailure = null;
            runFailure = new SandboxException(reason, "gone");
            assertEquals(reason, assertThrows(SandboxException.class, this::commit).reason());
        }
    }

    @Test
    void givesUpWhenReadingFailsOrTakesTooLong() {
        result = new CommandResult(128, "", "fatal", false, false, List.of());
        assertThrows(ContextUnreadableException.class, this::commit);

        result = new CommandResult(0, "", "", false, true, List.of());
        assertTrue(assertThrows(ContextUnreadableException.class, this::commit).getMessage().contains("30 seconds"));

        result = new CommandResult(0, "abc", "", true, false, List.of());
        assertThrows(ContextUnreadableException.class, this::commit);

        assertThrows(ContextUnreadableException.class, () -> commit(false, Duration.ZERO));
    }

    private RunAccess access() {
        return new RunAccess() {
            @Override
            public Optional<RunGrant> find(String token) {
                return Optional.empty();
            }

            @Override
            public boolean openWorkspace(RunId runId, int attempt) {
                return true;
            }

            @Override
            public Optional<CodeChange> startingChange(String token, RunId runId, int attempt) {
                return Optional.empty();
            }
        };
    }

    private SandboxApi sandboxes() {
        return new SandboxApi() {
            @Override
            public void create(SandboxSpec spec) {
                if (createFailure != null) {
                    throw createFailure;
                }
                created++;
            }

            @Override
            public CommandResult run(SandboxId id, Command command) {
                if (runFailure != null) {
                    throw runFailure;
                }
                return result;
            }

            @Override
            public Optional<ChangeSet> changes(SandboxId id) {
                return Optional.empty();
            }

            @Override
            public List<EgressRequest> egress(SandboxId id) {
                return List.of();
            }

            @Override
            public void destroy(SandboxId id) {}

            @Override
            public List<String> repositories() {
                return List.of();
            }
        };
    }
}
