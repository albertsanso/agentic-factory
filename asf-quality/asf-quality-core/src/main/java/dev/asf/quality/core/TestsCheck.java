package dev.asf.quality.core;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.platform.kernel.ChangedFile;
import dev.asf.platform.kernel.PatchReader;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.Severity;
import dev.asf.quality.core.domain.model.CheckContext;
import dev.asf.quality.core.domain.model.CheckResult;
import dev.asf.quality.core.domain.model.Finding;
import dev.asf.quality.core.domain.model.QualityRules;
import dev.asf.quality.core.domain.port.FactoryCheck;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Finds weakened tests in the change, from the patch alone: deleted test files, removed tests and assertions, and
 * new markers that disable a test. The change is compared with the base commit and with what the previous round of
 * the stage left, so that removing a test that a run added is noticed too. A line that is added again unchanged was
 * moved and does not count. The findings are of severity medium: removing a test can be right, and people decide.
 */
public class TestsCheck implements FactoryCheck {

    private static final Pattern NAME = Pattern.compile("([\\p{L}_$][\\p{L}\\p{N}_$]*)\\s*\\(");

    private final QualityRules rules;
    private final StageResults results;

    public TestsCheck(QualityRules rules, StageResults results) {
        this.rules = rules;
        this.results = results;
    }

    @Override
    public Set<QualityCheck> covers() {
        return Set.of(QualityCheck.TESTS);
    }

    @Override
    public CheckResult run(CheckContext context) {
        var current = files(context.change().map(CodeChange::patch).map(PatchReader::read).orElse(null));
        var previous = files(results.previousChange(
                        context.workItemId(), context.verification().stage(), context.verification().runId())
                .map(CodeChange::patch)
                .map(PatchReader::read)
                .orElse(null));

        var findings = new LinkedHashMap<String, Finding>();
        for (var rule : rules.tests()) {
            // Against the base: what the change removes, unless it adds it again somewhere.
            var added = counts(current);
            removals(rule, current.values().stream().filter(f -> rule.matches(f.path())).toList(), added, findings);
            disabled(rule, current, findings);

            // Against the previous round: what that round had added and is gone now.
            var lost = new ArrayList<ChangedFile>();
            var still = counts(current);
            for (var before : previous.values()) {
                if (!rule.matches(before.path())) {
                    continue;
                }
                var now = current.get(before.path());
                var gone = new ArrayList<ChangedFile.Line>();
                for (var line : before.added()) {
                    if (!take(still, line.text())) {
                        gone.add(line);
                    }
                }
                if (!gone.isEmpty()) {
                    // A file that the previous round created and that the change does not have any more.
                    var deleted = now == null && before.created();
                    lost.add(new ChangedFile(
                            before.path(), deleted, false, before.binary(), before.ordinary(), List.of(), gone));
                }
            }
            removals(rule, lost, new HashMap<>(), findings);
        }
        return new CheckResult(List.copyOf(findings.values()));
    }

    private static Map<String, ChangedFile> files(java.util.Optional<List<ChangedFile>> read) {
        var files = new LinkedHashMap<String, ChangedFile>();
        if (read == null) {
            return files;
        }
        read.orElseThrow(() -> new CheckBrokenException("The check 'tests' cannot read the change"))
                .forEach(file -> files.put(file.path(), file));
        return files;
    }

    /** How often each line is added across the change, ignoring its indentation. */
    private static Map<String, Integer> counts(Map<String, ChangedFile> files) {
        var counts = new HashMap<String, Integer>();
        files.values()
                .forEach(file -> file.added().forEach(line -> counts.merge(line.text().strip(), 1, Integer::sum)));
        return counts;
    }

    private static boolean take(Map<String, Integer> counts, String line) {
        var key = line.strip();
        var count = counts.getOrDefault(key, 0);
        if (count == 0) {
            return false;
        }
        counts.put(key, count - 1);
        return true;
    }

    private static void removals(
            QualityRules.TestRule rule,
            List<ChangedFile> files,
            Map<String, Integer> added,
            Map<String, Finding> findings) {
        for (var file : files) {
            if (file.deleted()) {
                var rest = new ArrayList<ChangedFile.Line>();
                for (var line : file.removed()) {
                    if (!line.text().isBlank() && !take(added, line.text())) {
                        rest.add(line);
                    }
                }
                // A file whose lines are all elsewhere was moved.
                if (!rest.isEmpty() || file.binary()) {
                    add(findings, "deleted-test-file", file.path(), 0, "",
                            "A test file was deleted", "What it tested is no longer checked");
                }
                continue;
            }
            var lines = file.removed();
            var used = new boolean[lines.size()];
            for (int i = 0; i < lines.size(); i++) {
                var line = lines.get(i);
                if (used[i] || !rule.test().matcher(line.text()).find()) {
                    continue;
                }
                used[i] = true;
                var key = signature(lines, i);
                if (key >= 0) {
                    used[key] = true;
                    var signature = lines.get(key).text();
                    if (take(added, signature)) {
                        take(added, line.text());
                        continue;
                    }
                    var name = NAME.matcher(signature);
                    add(findings, "removed-test", file.path(), 0, signature,
                            "A test was removed" + (name.find() ? ": " + display(name.group(1)) : ""),
                            "What it tested is no longer checked");
                } else if (!changedMarker(rule, file, added)) {
                    add(findings, "removed-test", file.path(), 0, line.text(),
                            "A test marker was removed", "The test no longer runs");
                }
            }
            for (int i = 0; i < lines.size(); i++) {
                var line = lines.get(i);
                if (!used[i] && rule.assertion().matcher(line.text()).find() && !take(added, line.text())) {
                    add(findings, "removed-assertion", file.path(), 0, line.text(),
                            "An assertion was removed or changed", "The test checks less than before");
                }
            }
        }
    }

    /** The line that declares what the marker at {@code marker} belongs to, if it was removed with it; or -1. */
    private static int signature(List<ChangedFile.Line> lines, int marker) {
        for (int i = marker + 1; i < lines.size(); i++) {
            if (lines.get(i).number() != lines.get(i - 1).number() + 1) {
                return -1;
            }
            var text = lines.get(i).text().strip();
            if (!text.isEmpty() && !text.startsWith("@")) {
                return text.contains("(") ? i : -1;
            }
        }
        return -1;
    }

    /** Whether the file adds a marker in place of the removed one, as an edited annotation does. */
    private static boolean changedMarker(
            QualityRules.TestRule rule, ChangedFile file, Map<String, Integer> added) {
        return file.added().stream()
                .anyMatch(line -> rule.test().matcher(line.text()).find() && take(added, line.text()));
    }

    private static void disabled(
            QualityRules.TestRule rule, Map<String, ChangedFile> current, Map<String, Finding> findings) {
        var removed = new HashMap<String, Integer>();
        current.values()
                .forEach(file -> file.removed().forEach(line -> removed.merge(line.text().strip(), 1, Integer::sum)));
        for (var file : current.values()) {
            if (!rule.matches(file.path())) {
                continue;
            }
            for (var line : file.added()) {
                if (rule.disabled().matcher(line.text()).find() && !take(removed, line.text())) {
                    add(findings, "disabled-test", file.path(), line.number(), line.text(),
                            "A marker that disables a test was added", "The test no longer runs");
                }
            }
        }
    }

    /** The text of a line has one character for each byte. */
    private static String display(String text) {
        return new String(text.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
    }

    private static void add(
            Map<String, Finding> findings,
            String rule,
            String path,
            int line,
            String text,
            String problem,
            String consequence) {
        var fingerprint = Fingerprints.of(QualityCheck.TESTS.label(), rule, path, text.strip());
        findings.putIfAbsent(fingerprint, new Finding(
                Severity.MEDIUM, QualityCheck.TESTS.label(), rule, path, line, problem, consequence, fingerprint));
    }
}
