package dev.asf.quality.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.EgressRequest;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxPurpose;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.quality.core.domain.model.SearchCriterion;
import dev.asf.quality.core.domain.port.SandboxRemovals;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RepositoryFindTest {

    private static final SearchCriterion DEPENDENCY = new SearchCriterion.Dependency("Maven", "a:b", "2.0");
    private static final SearchCriterion TEXT = new SearchCriterion.Text("needle", List.of("*.java"));

    private final Sandboxes sandboxes = new Sandboxes();

    @Test
    void aMatchIsFoundInASandboxOfTheScannersAtTheHead() {
        sandboxes.output = document("{\"path\":\"pom.xml\",\"name\":\"a:b\",\"version\":\"1.0\"}", "");

        var outcome = find(DEPENDENCY);

        assertEquals(SearchOutcome.Status.FOUND, outcome.status());
        assertEquals(List.of(new SearchOutcome.Match("pom.xml", "a:b", "1.0")), outcome.matches());
        assertEquals(SandboxPurpose.SCAN, sandboxes.spec.purpose());
        assertEquals(null, sandboxes.spec.start());
        assertEquals(
                List.of("asf-scan", "find",
                        "{\"kind\":\"dependency\",\"ecosystem\":\"Maven\",\"name\":\"a:b\",\"version\":\"2.0\"}"),
                sandboxes.command.arguments());
        assertEquals(1, sandboxes.destroyed);
    }

    @Test
    void noMatchIsNotFound() {
        sandboxes.output = document("", "");

        assertEquals(SearchOutcome.Status.NOT_FOUND, find(DEPENDENCY).status());
    }

    @Test
    void buildFilesThatCannotBeReadMakeADependencyUnknownButNotAText() {
        sandboxes.output = document("", "\"build.gradle\"");

        var outcome = find(DEPENDENCY);

        assertEquals(SearchOutcome.Status.UNKNOWN, outcome.status());
        assertTrue(outcome.reason().contains("build.gradle"), outcome.reason());
        assertFalse(outcome.retryable());
        assertEquals(SearchOutcome.Status.NOT_FOUND, find(TEXT).status());
    }

    @Test
    void whatKeepsTheSearchFromRunningIsUnknownWithItsReason() {
        sandboxes.createFails = new SandboxException(SandboxException.Reason.REJECTED, "no scanner image");
        unknown("no scanner image", false);
        sandboxes.createFails = new SandboxException(SandboxException.Reason.UNAVAILABLE, "down");
        unknown("down", true);
        sandboxes.createFails = null;

        sandboxes.exitCode = 2;
        unknown("build it again", false);
        sandboxes.exitCode = 1;
        unknown("exit code 1", true);
        sandboxes.exitCode = 0;
        sandboxes.timedOut = true;
        unknown("10 minutes", true);
        sandboxes.timedOut = false;
        sandboxes.truncated = true;
        unknown("cut off", false);
        sandboxes.truncated = false;
        sandboxes.output = "{}";
        unknown("cannot be read", false);

        assertEquals(7, sandboxes.destroyed);
    }

    private void unknown(String reason, boolean retryable) {
        var outcome = find(DEPENDENCY);
        assertEquals(SearchOutcome.Status.UNKNOWN, outcome.status());
        assertTrue(outcome.reason().contains(reason), outcome.reason());
        assertEquals(retryable, outcome.retryable(), reason);
    }

    private SearchOutcome find(SearchCriterion criterion) {
        var cleanup = new SandboxCleanup(sandboxes, new Removals());
        return new RepositoryFind(sandboxes, cleanup).find(UUID.randomUUID(), 1, "demo", criterion);
    }

    private static String document(String matches, String unread) {
        return "{\"format\":\"asf-find/1\",\"vulnerabilityData\":null,\"matches\":[" + matches
                + "],\"more\":false,\"unread\":[" + unread + "],\"failed\":[]}";
    }

    private static final class Removals implements SandboxRemovals {

        @Override
        public void record(SandboxId id) {}

        @Override
        public List<SandboxId> takeDue() {
            return new ArrayList<>();
        }

        @Override
        public void removed(SandboxId id) {}
    }

    private static final class Sandboxes implements SandboxApi {

        SandboxSpec spec;
        Command command;
        SandboxException createFails;
        String output;
        int exitCode;
        boolean timedOut;
        boolean truncated;
        int destroyed;

        @Override
        public void create(SandboxSpec created) {
            spec = created;
            if (createFails != null) {
                throw createFails;
            }
        }

        @Override
        public CommandResult run(SandboxId id, Command run) {
            command = run;
            return new CommandResult(exitCode, output, "", truncated, timedOut, List.of());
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
        public void destroy(SandboxId id) {
            destroyed++;
        }

        @Override
        public List<String> repositories() {
            return List.of("demo");
        }
    }
}
