package dev.asf.quality.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.execution.api.ApplicationStart;
import dev.asf.execution.api.ApplicationStarted;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.EgressRequest;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.Severity;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.core.domain.model.CheckContext;
import dev.asf.quality.core.domain.model.CheckResult;
import dev.asf.quality.core.domain.model.Criteria;
import dev.asf.quality.core.domain.model.EndToEndRule;
import dev.asf.quality.core.domain.model.Verification;
import dev.asf.quality.core.domain.port.SandboxRemovals;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EndToEndCheckTest {

    private final Sandboxes sandboxes = new Sandboxes();
    private EndToEndRule rule = new EndToEndRule(
            List.of("build"), List.of("start"), 8080, "/", Duration.ofMinutes(2), List.of("test"));

    @Test
    void passesWithOneRunAndOneSandbox() {
        var result = run();

        assertTrue(result.criteria().getFirst().met());
        assertNull(result.output());
        assertEquals(1, sandboxes.specs.size());
        assertEquals(8080, sandboxes.specs.getFirst().application().port());
        assertEquals(List.of("build", "start", "test"), sandboxes.steps);
        assertEquals(1, sandboxes.destroyed.size());
    }

    @Test
    void skipsABuildThatThereIsNot() {
        rule = new EndToEndRule(List.of(), List.of("start"), 8080, "/", Duration.ofMinutes(2), List.of("test"));

        run();

        assertEquals(List.of("start", "test"), sandboxes.steps);
    }

    @Test
    void isNotMetWhenAStepFailsOnlyWithTheChange() {
        for (var step : List.of("build", "start", "test")) {
            sandboxes.reset();
            sandboxes.failsWithChange = step;

            var result = run();

            var criterion = result.criteria().getFirst();
            var named = step.equals("test") ? "tests" : step;
            assertTrue(!criterion.met(), step);
            assertTrue(criterion.measured().startsWith(named + " failed"), criterion.measured());
            assertEquals("output of " + step, result.output().text());
            assertEquals(2, sandboxes.specs.size(), "the base was run once");
            assertEquals(2, sandboxes.destroyed.size());
        }
    }

    @Test
    void namesAStepThatDoesNotEndInTime() {
        sandboxes.failsWithChange = "test";
        sandboxes.timesOut = true;

        assertTrue(run().criteria().getFirst().measured().contains("10 minutes"));
    }

    @Test
    void isBrokenWhenItFailsWithoutTheChangeToo() {
        for (var step : List.of("build", "start", "test")) {
            sandboxes.reset();
            sandboxes.failsWithChange = step;
            sandboxes.failsWithoutChange = step;

            var broken = assertThrows(CheckBrokenException.class, this::run);

            assertTrue(broken.getMessage().contains("without the change too"), broken.getMessage());
            assertTrue(!broken.getMessage().contains("output of"), broken.getMessage());
        }
    }

    @Test
    void anEmptyChangeIsMetWithoutARun() {
        var verification = verification();

        var result = check().run(new CheckContext(verification, verification.workItemId(), "demo", Optional.empty()));

        assertTrue(result.criteria().getFirst().met());
        assertTrue(sandboxes.specs.isEmpty());
    }

    @Test
    void isTriedAgainWithoutASandboxAndBrokenWhenItIsRefused() {
        sandboxes.failure = new SandboxException(SandboxException.Reason.UNAVAILABLE, "down");
        assertThrows(CheckUnavailableException.class, this::run);

        sandboxes.failure = new SandboxException(SandboxException.Reason.REJECTED, "no image for the door");
        var broken = assertThrows(CheckBrokenException.class, this::run);

        assertTrue(broken.getMessage().contains("door"), broken.getMessage());
    }

    @Test
    void cutsTheOutputToItsEnd() {
        sandboxes.failsWithChange = "test";
        sandboxes.output = "x".repeat(20_000) + "the end";

        var text = run().output().text();

        assertEquals(EndToEndCheck.MAX_OUTPUT, text.length());
        assertTrue(text.endsWith("the end"));
    }

    @Test
    void listsTheRequestsToOtherHosts() {
        sandboxes.egress = List.of(new EgressRequest(1, Instant.EPOCH, "other.test", 443, "REFUSED", "NOT_LISTED"));

        var notes = run().notes();

        assertTrue(notes.getFirst().contains("other.test:443 REFUSED"), notes.toString());
    }

    @Test
    void isBrokenForARepositoryWithoutSettings() {
        rule = null;

        assertThrows(CheckBrokenException.class, this::run);
    }

    private CheckResult run() {
        var verification = verification();
        var patch = "diff --git a/A b/A\n--- a/A\n+++ b/A\n@@ -1 +1,2 @@\n a\n+b\n";
        var change = new CodeChange("base", Patch.of(patch.getBytes(StandardCharsets.UTF_8)));
        return check().run(new CheckContext(verification, verification.workItemId(), "demo", Optional.of(change)));
    }

    private static Verification verification() {
        return Verification.request(
                new UUID(0, 1), new WorkItemId(new UUID(0, 2)), new RunId(new UUID(0, 3)), "test",
                new Criteria(Set.of(QualityCheck.END_TO_END), Severity.HIGH, null), Instant.EPOCH);
    }

    private EndToEndCheck check() {
        return new EndToEndCheck(
                _ -> Optional.ofNullable(rule), sandboxes, new SandboxCleanup(sandboxes, new NoRemovals()));
    }

    private static class NoRemovals implements SandboxRemovals {
        @Override
        public void record(SandboxId id) {}

        @Override
        public List<SandboxId> takeDue() {
            return List.of();
        }

        @Override
        public void removed(SandboxId id) {}
    }

    private static class Sandboxes implements SandboxApi {

        final List<SandboxSpec> specs = new ArrayList<>();
        final Map<SandboxId, Boolean> changed = new HashMap<>();
        final List<String> steps = new ArrayList<>();
        final List<SandboxId> destroyed = new ArrayList<>();
        List<EgressRequest> egress = List.of();
        String failsWithChange = "";
        String failsWithoutChange = "";
        String output;
        boolean timesOut;
        SandboxException failure;

        void reset() {
            specs.clear();
            steps.clear();
            destroyed.clear();
        }

        private boolean fails(SandboxId id, String step) {
            return step.equals(changed.get(id) ? failsWithChange : failsWithoutChange);
        }

        @Override
        public void create(SandboxSpec spec) {
            if (failure != null) {
                throw failure;
            }
            specs.add(spec);
            changed.put(spec.id(), spec.start().patch().size() > 0);
        }

        @Override
        public CommandResult run(SandboxId id, Command command) {
            var step = command.arguments().getFirst();
            steps.add(step);
            var failed = fails(id, step);
            var printed = output != null ? output : "output of " + step;
            return new CommandResult(failed ? 1 : 0, printed, "", false, failed && timesOut, List.of());
        }

        @Override
        public ApplicationStarted startApplication(SandboxId id, ApplicationStart start) {
            steps.add("start");
            var failed = fails(id, "start");
            return new ApplicationStarted(
                    failed ? ApplicationStarted.Outcome.NOT_READY : ApplicationStarted.Outcome.READY,
                    null,
                    "output of start");
        }

        @Override
        public Optional<ChangeSet> changes(SandboxId id) {
            return Optional.empty();
        }

        @Override
        public List<EgressRequest> egress(SandboxId id) {
            return egress;
        }

        @Override
        public void destroy(SandboxId id) {
            destroyed.add(id);
        }

        @Override
        public List<String> repositories() {
            return List.of("demo");
        }
    }
}
