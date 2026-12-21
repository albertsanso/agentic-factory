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
import dev.asf.execution.api.SandboxPurpose;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.Severity;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.core.domain.model.CheckContext;
import dev.asf.quality.core.domain.model.CheckResult;
import dev.asf.quality.core.domain.model.Criteria;
import dev.asf.quality.core.domain.model.Finding;
import dev.asf.quality.core.domain.model.QualityRules;
import dev.asf.quality.core.domain.model.Verification;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The policy on the facts of the scanners. */
class ScanCheckTest {

    /** Adds line 2 to Keys.java and a dependency to the lock file. */
    private static final String PATCH = """
            diff --git a/Keys.java b/Keys.java
            index 1111111..2222222 100644
            --- a/Keys.java
            +++ b/Keys.java
            @@ -1 +1,2 @@
             class Keys {}
            +String token = "x";
            diff --git a/build.gradle b/build.gradle
            index 1111111..2222222 100644
            --- a/build.gradle
            +++ b/build.gradle
            @@ -1 +1,2 @@
             dependencies {
            +  implementation 'a:b:1'
            """;

    private final Sandboxes sandboxes = new Sandboxes();
    private final Removals removals = new Removals();
    private final QualityRules rules = new QualityRules(
            Duration.ofDays(30),
            new QualityRules.Dependencies(Set.of("registry.npmjs.org"), Set.of("MIT")),
            List.of());

    @Test
    void runsInASandboxOfTheScannersAndDestroysIt() {
        sandboxes.output = document("\"secrets\":[]", null, null);

        run(QualityCheck.SECRETS);

        assertEquals(SandboxPurpose.SCAN, sandboxes.spec.purpose());
        assertEquals(List.of("asf-scan", "secrets"), sandboxes.command.arguments());
        assertTrue(sandboxes.destroyed);
    }

    @Test
    void onlyACredentialOnAnAddedLineCounts() {
        sandboxes.output = document(
                "\"secrets\":[{\"rule\":\"pat\",\"path\":\"Keys.java\",\"line\":2},"
                        + "{\"rule\":\"pat\",\"path\":\"Keys.java\",\"line\":1}]",
                null, null);

        var findings = run(QualityCheck.SECRETS).findings();

        assertEquals(List.of(2), findings.stream().map(Finding::line).toList());
        assertEquals(Severity.HIGH, findings.getFirst().severity());
    }

    @Test
    void mapsTheSeveritiesOfUnsafeCodeAndLeavesOtherRulesToTheReviewer() {
        var entry = "{\"rule\":\"java.%s\",\"severity\":\"%s\",\"category\":\"%s\",\"weakness\":\"\","
                + "\"path\":\"Keys.java\",\"line\":2}";
        sandboxes.output = document(null, "\"code\":[" + entry.formatted("a", "ERROR", "security") + ","
                + entry.formatted("b", "WARNING", "security") + ","
                + entry.formatted("c", "ERROR", "best-practice") + "]", null);

        var findings = run(QualityCheck.CODE).findings();

        assertEquals(List.of(Severity.HIGH, Severity.MEDIUM), findings.stream().map(Finding::severity).toList());
    }

    @Test
    void judgesNewDependenciesAndTheVulnerabilitiesOfAddedVersions() {
        sandboxes.output = document(null, null, """
                "vulnerabilities":[
                  {"path":"package-lock.json","ecosystem":"npm","name":"old","version":"1","id":"X-1","severity":"high"},
                  {"path":"package-lock.json","ecosystem":"npm","name":"bad","version":"2","id":"X-2","severity":"critical"}],
                "dependencies":{"base":[%s],"change":[%s,%s,%s,%s]}"""
                .formatted(
                        dependency("old", "1", "registry.npmjs.org", "MIT"),
                        dependency("old", "1", "registry.npmjs.org", "MIT"),
                        dependency("bad", "2", "registry.npmjs.org", "MIT"),
                        dependency("elsewhere", "1", "evil.example", "MIT"),
                        dependency("hidden", "1", "", "")));

        var findings = run(QualityCheck.DEPENDENCIES).findings();

        var vulnerable = findings.stream().filter(f -> f.rule().equals("X-2")).findFirst().orElseThrow();
        assertEquals(Severity.HIGH, vulnerable.severity());
        assertTrue(findings.stream().noneMatch(f -> f.rule().equals("X-1")), "the vulnerability was there before");
        var added = findings.stream().filter(f -> f.rule().equals("new-dependency")).toList();
        assertEquals(
                List.of(Severity.LOW, Severity.HIGH, Severity.MEDIUM),
                added.stream().map(Finding::severity).toList());
        assertTrue(added.getLast().problem().contains("unknown source"), added.getLast().problem());
    }

    @Test
    void aBuildFileWithoutAReaderIsOfUnknownSource() {
        sandboxes.output = document(null, null, """
                "vulnerabilities":[],"dependencies":{"base":[],"change":[]}""")
                .replace("\"unread\":[]", "\"unread\":[\"build.gradle\"]");

        var finding = run(QualityCheck.DEPENDENCIES).findings().getFirst();

        assertEquals("unknown-source", finding.rule());
        assertEquals(Severity.MEDIUM, finding.severity());
    }

    @Test
    void oldVulnerabilityDataIsAFinding() {
        sandboxes.output = document(null, null, """
                "vulnerabilities":[],"dependencies":{"base":[],"change":[]}""")
                .replace("2026-01-01", "2025-01-01");

        assertEquals("old-vulnerability-data", run(QualityCheck.DEPENDENCIES).findings().getFirst().rule());
    }

    @Test
    void aFailedToolIsNeverAnEmptyResult() {
        sandboxes.output = document(null, null, null)
                .replace("\"failed\":[]", "\"failed\":[{\"tool\":\"gitleaks\",\"reason\":\"exit 3\"}]");

        var failure = assertThrows(CheckBrokenException.class, () -> run(QualityCheck.SECRETS));

        assertTrue(failure.getMessage().contains("gitleaks"), failure.getMessage());
    }

    @Test
    void aMissingSectionACutOrAStrangeDocumentIsBroken() {
        var complete = document("\"secrets\":[]", null, null);
        for (var output : List.of(
                document(null, null, null),
                complete.substring(0, complete.length() - 3),
                complete.replace("\"format\":1", "\"format\":2"),
                complete.replace("\"unread\":[]", "\"unread\":[],\"extra\":1"),
                complete + "{}",
                "")) {
            sandboxes.output = output;
            assertThrows(CheckBrokenException.class, () -> run(QualityCheck.SECRETS), output);
        }
        sandboxes.output = complete;
        sandboxes.truncated = true;
        assertThrows(CheckBrokenException.class, () -> run(QualityCheck.SECRETS));
    }

    @Test
    void anUnavailableSandboxIsTriedAgainAndARejectedOneIsBroken() {
        sandboxes.failure = new SandboxException(SandboxException.Reason.UNAVAILABLE, "down");
        assertThrows(CheckUnavailableException.class, () -> run(QualityCheck.SECRETS));

        sandboxes.failure = new SandboxException(SandboxException.Reason.REJECTED, "set ASF_SANDBOX_SCANNER_IMAGE");
        var broken = assertThrows(CheckBrokenException.class, () -> run(QualityCheck.SECRETS));
        assertTrue(broken.getMessage().contains("'secrets'"), broken.getMessage());
    }

    @Test
    void aSandboxThatCannotBeRemovedIsNotedAndRemovedLater() {
        sandboxes.output = document("\"secrets\":[]", null, null);
        sandboxes.destroyFails = true;

        run(QualityCheck.SECRETS);

        assertEquals(1, removals.noted.size());
        sandboxes.destroyFails = false;
        removals.due = new ArrayList<>(removals.noted);
        new SandboxCleanup(sandboxes, removals).removeDue();
        assertEquals(List.of(), removals.noted);
        assertTrue(sandboxes.destroyed);
    }

    private static class Removals implements dev.asf.quality.core.domain.port.SandboxRemovals {
        final List<SandboxId> noted = new ArrayList<>();
        List<SandboxId> due = new ArrayList<>();

        @Override
        public void record(SandboxId id) {
            noted.add(id);
        }

        @Override
        public List<SandboxId> takeDue() {
            return due;
        }

        @Override
        public void removed(SandboxId id) {
            noted.remove(id);
        }
    }

    private CheckResult run(QualityCheck check) {
        var verification = Verification.request(
                new UUID(0, 1), new WorkItemId(new UUID(0, 2)), new RunId(new UUID(0, 3)), "test",
                new Criteria(Set.of(check), Severity.HIGH, null), Instant.EPOCH);
        var change = new CodeChange("base", Patch.of(PATCH.getBytes(StandardCharsets.UTF_8)));
        var clock = Clock.fixed(Instant.parse("2026-01-10T00:00:00Z"), ZoneOffset.UTC);
        return new ScanCheck(sandboxes, new SandboxCleanup(sandboxes, removals), rules, clock)
                .run(new CheckContext(verification, verification.workItemId(), "demo", Optional.of(change)));
    }

    private static String dependency(String name, String version, String source, String licence) {
        return ("{\"path\":\"package-lock.json\",\"ecosystem\":\"npm\",\"name\":\"%s\",\"version\":\"%s\","
                + "\"source\":\"%s\",\"licence\":\"%s\"}").formatted(name, version, source, licence);
    }

    private static String document(String secrets, String code, String dependencies) {
        return "{\"format\":1,\"vulnerabilityData\":\"2026-01-01\",\"failed\":[],"
                + (secrets == null ? "\"secrets\":null" : secrets) + ","
                + (code == null ? "\"code\":null" : code) + ","
                + (dependencies == null ? "\"vulnerabilities\":null,\"dependencies\":null" : dependencies)
                + ",\"unread\":[],\"unparsed\":[]}";
    }

    private static class Sandboxes implements SandboxApi {

        SandboxSpec spec;
        Command command;
        String output = "";
        boolean truncated;
        boolean destroyed;
        SandboxException failure;

        @Override
        public void create(SandboxSpec spec) {
            if (failure != null) {
                throw failure;
            }
            this.spec = spec;
        }

        @Override
        public CommandResult run(SandboxId id, Command command) {
            this.command = command;
            return new CommandResult(0, output, "", truncated, false, new ArrayList<>());
        }

        boolean destroyFails;

        @Override
        public void destroy(SandboxId id) {
            if (destroyFails) {
                throw new SandboxException(SandboxException.Reason.UNAVAILABLE, "down");
            }
            destroyed = true;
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
