package dev.asf.quality.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.api.CodeChange;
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
import dev.asf.quality.core.domain.model.CoverageRule;
import dev.asf.quality.core.domain.model.Criteria;
import dev.asf.quality.core.domain.model.LineCount;
import dev.asf.quality.core.domain.model.QualityRules;
import dev.asf.quality.core.domain.model.Verification;
import dev.asf.quality.core.domain.port.CoverageBaselines;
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

class CoverageCheckTest {

    /** Adds a line to a source file of the package a. */
    private static final String PATCH = """
            diff --git a/src/main/java/a/A.java b/src/main/java/a/A.java
            index 1111111..2222222 100644
            --- a/src/main/java/a/A.java
            +++ b/src/main/java/a/A.java
            @@ -1 +1,2 @@
             class A {}
            +class B {}
            """;

    private final Sandboxes sandboxes = new Sandboxes();
    private final Map<String, LineCount> baselines = new HashMap<>();
    private CoverageRule rule =
            new CoverageRule(List.of("mvn", "verify"), "target/jacoco.xml", CoverageRule.Format.JACOCO);

    @Test
    void namesTheMeasuredAndTheRequiredValueWhenTheCoverageIsTooLow() {
        sandboxes.report = jacoco(6, 4);
        sandboxes.base = jacoco(6, 4);

        var criterion = run(80).criteria().getFirst();

        assertEquals("60.0%", criterion.measured());
        assertTrue(criterion.required().contains("80%"));
        assertTrue(!criterion.met());
    }

    @Test
    void isMetWhenTheChangedFilesReachTheMinimum() {
        sandboxes.report = jacoco(9, 1);
        sandboxes.base = jacoco(9, 1);

        assertTrue(run(80).criteria().getFirst().met());
    }

    @Test
    void aLowerTotalIsAFindingAndTheBaseIsMeasuredOnce() {
        sandboxes.report = jacoco(5, 5);
        sandboxes.base = jacoco(9, 1);

        var finding = run(10).findings().getFirst();
        run(10);

        assertEquals(Severity.MEDIUM, finding.severity());
        assertTrue(finding.problem().contains("90.0% to 50.0%"), finding.problem());
        assertEquals(1, sandboxes.started.stream().filter(s -> s.start().patch().size() == 0).count());
        assertEquals(2, sandboxes.started.stream().filter(s -> s.start().patch().size() > 0).count());
    }

    @Test
    void aChangedFileThatTheReportDoesNotNameIsALowFinding() {
        sandboxes.report = jacoco(9, 1).replace("A.java", "Other.java");
        sandboxes.base = sandboxes.report;

        var result = run(80);

        assertEquals("coverage-not-measured", result.findings().getFirst().rule());
        assertEquals(Severity.LOW, result.findings().getFirst().severity());
    }

    @Test
    void readsLcov() {
        rule = new CoverageRule(List.of("npm", "test"), "coverage/lcov.info", CoverageRule.Format.LCOV);
        var report = "SF:/workspace/repo/src/main/java/a/A.java\nLF:4\nLH:1\nend_of_record\n";

        var files = CoverageReports.read(rule.format(), report.getBytes(StandardCharsets.UTF_8));

        assertEquals(new LineCount(1, 4), files.get("/workspace/repo/src/main/java/a/A.java"));
    }

    @Test
    void aReportThatCountsNoLineIsBrokenAndNoBaseIsKept() {
        sandboxes.base = jacoco(0, 0);
        sandboxes.report = jacoco(9, 1);

        var broken = assertThrows(CheckBrokenException.class, () -> run(80));

        assertTrue(broken.getMessage().contains("no line to count"), broken.getMessage());
        assertTrue(baselines.isEmpty());

        var withoutTotals = "SF:src/main/java/a/A.java\nDA:1,1\nend_of_record\n".getBytes(StandardCharsets.UTF_8);
        var lcov = assertThrows(CheckBrokenException.class,
                () -> CoverageReports.read(CoverageRule.Format.LCOV, withoutTotals));
        assertTrue(lcov.getMessage().contains("LF and LH"), lcov.getMessage());
    }

    @Test
    void doesNotLoadExternalEntities() {
        var hostile = "<?xml version=\"1.0\"?><!DOCTYPE report [<!ENTITY x SYSTEM \"file:///etc/passwd\">]>"
                + "<report><package name=\"&x;\"><sourcefile name=\"A.java\">"
                + "<counter type=\"LINE\" missed=\"0\" covered=\"1\"/></sourcefile></package></report>";

        assertThrows(CheckBrokenException.class,
                () -> CoverageReports.read(CoverageRule.Format.JACOCO, hostile.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void aBuildThatFailsOrTakesTooLongIsBroken() {
        sandboxes.exit = 1;
        assertThrows(CheckBrokenException.class, () -> run(80));

        sandboxes.exit = 0;
        sandboxes.timedOut = true;
        assertThrows(CheckBrokenException.class, () -> run(80));
        assertEquals(sandboxes.started.size(), sandboxes.destroyed);
    }

    @Test
    void anUnavailableSandboxIsTriedAgain() {
        sandboxes.failure = new SandboxException(SandboxException.Reason.UNAVAILABLE, "down");

        assertThrows(CheckUnavailableException.class, () -> run(80));
    }

    @Test
    void isBrokenForARepositoryThatCannotBeMeasured() {
        rule = null;

        assertThrows(CheckBrokenException.class, () -> run(80));
    }

    @Test
    void aGainIsMetWhenMoreLinesRunAndShowsBothValues() {
        sandboxes.base = jacoco(9000, 1000);
        sandboxes.report = jacoco(9001, 999);

        var criterion = runGain().criteria().getFirst();

        assertEquals("coverage-gain", criterion.name());
        assertTrue(criterion.met());
        assertEquals("90.0% (9000 of 10000 lines) before, 90.0% (9001 of 10000 lines) with the change",
                criterion.measured());
        assertEquals(0, sandboxes.started.getFirst().start().patch().size(), "the base comes first");
    }

    @Test
    void noGainIsNotMet() {
        sandboxes.base = jacoco(9, 1);
        sandboxes.report = jacoco(9, 1);

        var criterion = runGain().criteria().getFirst();

        assertTrue(!criterion.met());
        assertEquals("90.0% (9 of 10 lines) before, 90.0% (9 of 10 lines) with the change", criterion.measured());
    }

    @Test
    void aBaseThatDoesNotBuildCannotBeChecked() {
        sandboxes.exit = 1;
        assertThrows(CheckBrokenException.class, this::runGain);

        assertEquals(1, sandboxes.started.size(), "the change was not built");
    }

    @Test
    void aChangeThatDoesNotBuildDoesNotMeetTheGain() {
        sandboxes.base = jacoco(9, 1);
        sandboxes.changeExit = 1;

        var failed = runGain().criteria().getFirst();

        assertTrue(!failed.met());
        assertTrue(failed.measured().contains("90.0%") && failed.measured().contains("exit code 1"),
                failed.measured());

        sandboxes.changeExit = 0;
        sandboxes.changeTimesOut = true;
        var late = runGain().criteria().getFirst();

        assertTrue(!late.met());
        assertTrue(late.measured().contains("longer than 10 minutes"), late.measured());
    }

    @Test
    void anEmptyChangeMeetsTheGain() {
        var verification = verification(Set.of(QualityCheck.COVERAGE_GAIN), null);

        var result = check().run(
                new CheckContext(verification, verification.workItemId(), "demo", Optional.empty()));

        assertTrue(result.criteria().getFirst().met());
        assertTrue(sandboxes.started.isEmpty());
    }

    private CheckResult runGain() {
        return run(Set.of(QualityCheck.COVERAGE_GAIN), null);
    }

    private CheckResult run(Integer minimum) {
        return run(Set.of(QualityCheck.TESTS), minimum);
    }

    private CheckResult run(Set<QualityCheck> checks, Integer minimum) {
        var verification = verification(checks, minimum);
        var change = new CodeChange("base", Patch.of(PATCH.getBytes(StandardCharsets.UTF_8)));
        return check().run(new CheckContext(verification, verification.workItemId(), "demo", Optional.of(change)));
    }

    private static Verification verification(Set<QualityCheck> checks, Integer minimum) {
        return Verification.request(
                new UUID(0, 1), new WorkItemId(new UUID(0, 2)), new RunId(new UUID(0, 3)), "test",
                new Criteria(checks, Severity.HIGH, minimum), Instant.EPOCH);
    }

    private CoverageCheck check() {
        var store = new CoverageBaselines() {
            @Override
            public Optional<LineCount> find(String repository, String commit, String command) {
                return Optional.ofNullable(baselines.get(repository + commit + command));
            }

            @Override
            public void save(String repository, String commit, String command, LineCount total) {
                baselines.put(repository + commit + command, total);
            }
        };
        var quality = new QualityRules(
                Duration.ofDays(30), new QualityRules.Dependencies(Set.of(), Set.of()), List.of());
        return new CoverageCheck(
                _ -> Optional.ofNullable(rule), quality, sandboxes, store,
                new SandboxCleanup(sandboxes, new NoRemovals()));
    }

    private static class NoRemovals implements dev.asf.quality.core.domain.port.SandboxRemovals {
        @Override
        public void record(SandboxId id) {}

        @Override
        public List<SandboxId> takeDue() {
            return List.of();
        }

        @Override
        public void removed(SandboxId id) {}
    }

    private static String jacoco(int covered, int missed) {
        return """
                <?xml version="1.0"?><!DOCTYPE report PUBLIC "-//JACOCO//DTD Report 1.1//EN" "report.dtd">
                <report name="x"><package name="a"><sourcefile name="A.java">
                <counter type="LINE" missed="%d" covered="%d"/>
                </sourcefile></package></report>""".formatted(missed, covered);
    }

    /** Gives the report of the change, or that of the base for a sandbox without a change. */
    private static class Sandboxes implements SandboxApi {

        final List<SandboxSpec> started = new ArrayList<>();
        final Map<SandboxId, ChangeSet> starts = new HashMap<>();
        String report = "";
        String base = "";
        int exit;
        boolean timedOut;
        /** As {@code exit} and {@code timedOut}, for a sandbox with a change only. */
        int changeExit;
        boolean changeTimesOut;
        SandboxException failure;
        int destroyed;

        @Override
        public void create(SandboxSpec spec) {
            if (failure != null) {
                throw failure;
            }
            started.add(spec);
            starts.put(spec.id(), spec.start());
        }

        @Override
        public CommandResult run(SandboxId id, Command command) {
            var changed = starts.get(id).patch().size() > 0;
            return new CommandResult(
                    changed && changeExit != 0 ? changeExit : exit, "", "", false,
                    timedOut || changed && changeTimesOut, List.of());
        }

        @Override
        public Optional<byte[]> readFile(SandboxId id, String path) {
            var text = starts.get(id).patch().size() == 0 ? base : report;
            return Optional.of(text.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public void destroy(SandboxId id) {
            destroyed++;
        }

        @Override
        public Optional<ChangeSet> changes(SandboxId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<EgressRequest> egress(SandboxId id) {
            return List.of();
        }

        @Override
        public List<String> repositories() {
            return List.of();
        }
    }
}
