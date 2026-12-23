package dev.asf.quality.core;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.platform.kernel.ChangedFile;
import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.PatchReader;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.Severity;
import dev.asf.quality.core.domain.model.CheckContext;
import dev.asf.quality.core.domain.model.CheckResult;
import dev.asf.quality.core.domain.model.Criteria;
import dev.asf.quality.core.domain.model.CoverageRule;
import dev.asf.quality.core.domain.model.Criterion;
import dev.asf.quality.core.domain.model.Finding;
import dev.asf.quality.core.domain.model.LineCount;
import dev.asf.quality.core.domain.model.QualityRules;
import dev.asf.quality.core.domain.port.CoverageBaselines;
import dev.asf.quality.core.domain.port.CoverageRules;
import dev.asf.quality.core.domain.port.FactoryCheck;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Measures the line coverage in a fresh sandbox of the repository, as a claim of an agent is no proof. It runs when a
 * stage asks for a minimum coverage or a gain in coverage, or for the check {@code tests} of a repository that says
 * how to measure it: it then also compares the total with that of the base commit. For a gain, a build that succeeds
 * without the change and not with it is a result, not a check that could not run.
 */
public class CoverageCheck implements FactoryCheck {

    private static final Duration TIMEOUT = Duration.ofMinutes(10);
    private static final Map<CoverageRule.Format, Set<String>> SOURCES = Map.of(
            CoverageRule.Format.JACOCO, Set.of("java", "kt", "scala", "groovy"),
            CoverageRule.Format.LCOV, Set.of("js", "jsx", "ts", "tsx", "py", "c", "cc", "cpp", "go", "rs", "rb"));

    private final CoverageRules rules;
    private final QualityRules quality;
    private final SandboxApi sandboxes;
    private final CoverageBaselines baselines;
    private final SandboxCleanup cleanup;

    public CoverageCheck(
            CoverageRules rules,
            QualityRules quality,
            SandboxApi sandboxes,
            CoverageBaselines baselines,
            SandboxCleanup cleanup) {
        this.cleanup = cleanup;
        this.rules = rules;
        this.quality = quality;
        this.sandboxes = sandboxes;
        this.baselines = baselines;
    }

    /** Apart from this, it adds to the check {@code tests}, which {@code TestsCheck} provides. */
    @Override
    public Set<QualityCheck> covers() {
        return Set.of(QualityCheck.COVERAGE_GAIN);
    }

    @Override
    public boolean providesCoverage() {
        return true;
    }

    @Override
    public boolean applies(Criteria criteria) {
        return criteria.minCoverage() != null
                || criteria.checks().contains(QualityCheck.TESTS)
                || criteria.checks().contains(QualityCheck.COVERAGE_GAIN);
    }

    @Override
    public CheckResult run(CheckContext context) {
        var minimum = context.criteria().minCoverage();
        var gain = context.criteria().checks().contains(QualityCheck.COVERAGE_GAIN);
        var rule = rules.of(context.repository()).orElse(null);
        if (rule == null) {
            if (minimum != null || gain) {
                throw new CheckBrokenException("The check 'coverage' cannot run: the repository '%s' has no coverage"
                        .formatted(context.repository()));
            }
            return new CheckResult(List.of());
        }
        if (context.change().isEmpty() || context.change().get().patch().size() == 0) {
            var criteria = new ArrayList<>(met(minimum, "no change"));
            if (gain) {
                criteria.add(gained("no change", true));
            }
            return new CheckResult(List.of(), criteria, null);
        }
        var change = context.change().get();
        // Before the change for a gain: without a base that builds, a build with the change says nothing.
        var before = gain ? baseline(context, rule, change) : null;
        Map<String, LineCount> files;
        try {
            files = measure(context, rule, new ChangeSet(change.baseCommit(), change.patch(), change.threeWay()),
                    "change");
        } catch (BuildFailedException e) {
            if (!gain) {
                throw e;
            }
            var criteria = new ArrayList<Criterion>();
            if (minimum != null) {
                criteria.add(new Criterion(
                        "coverage", "at least %d%% of the lines of the changed files".formatted(minimum),
                        "not measured", false));
            }
            criteria.add(gained("%s before, with the change %s".formatted(lines(before), e.what), false));
            return new CheckResult(List.of(), criteria, null);
        }

        var findings = new ArrayList<Finding>();
        var changed = new LineCount(0, 0);
        var measured = 0;
        var unnamed = new ArrayList<String>();
        for (var file : changedSources(change, rule)) {
            var named = files.entrySet().stream()
                    .filter(entry -> names(entry.getKey(), file))
                    .map(Map.Entry::getValue)
                    .reduce(LineCount::plus);
            if (named.isPresent()) {
                changed = changed.plus(named.get());
                measured++;
            } else {
                unnamed.add(file);
            }
        }
        for (var file : unnamed) {
            findings.add(finding(Severity.LOW, "coverage-not-measured", file,
                    "The coverage report does not name this changed file", "Whether tests run it is unknown", file));
        }

        var total = files.values().stream().reduce(new LineCount(0, 0), LineCount::plus);
        var base = before != null ? before : baseline(context, rule, change);
        if (total.percent() < base.percent()) {
            findings.add(finding(Severity.MEDIUM, "coverage-lower", "",
                    "The total line coverage fell from %s to %s".formatted(percent(base), percent(total)),
                    "Less of the code is tested than before the change", change.baseCommit()));
        }

        var criteria = new ArrayList<Criterion>();
        if (minimum != null) {
            var required = "at least %d%% of the lines of the changed files".formatted(minimum);
            criteria.add(measured == 0
                    ? new Criterion("coverage", required, "no measurable changed file", true)
                    : new Criterion("coverage", required, percent(changed), changed.percent() >= minimum));
        }
        if (gain) {
            criteria.add(gained("%s before, %s with the change".formatted(lines(base), lines(total)),
                    total.percent() > base.percent()));
        }
        return new CheckResult(findings, criteria, null);
    }

    private static Criterion gained(String measured, boolean met) {
        return new Criterion(
                QualityCheck.COVERAGE_GAIN.label(), "higher line coverage than without the change", measured, met);
    }

    /** A small gain disappears in the rounded percentage of a large repository, so the lines are named too. */
    private static String lines(LineCount count) {
        return "%s (%d of %d lines)".formatted(percent(count), count.covered(), count.total());
    }

    private static List<Criterion> met(Integer minimum, String measured) {
        return minimum == null
                ? List.of()
                : List.of(new Criterion("coverage", "at least %d%%".formatted(minimum), measured, true));
    }

    private LineCount baseline(CheckContext context, CoverageRule rule, CodeChange change) {
        var command = String.join("\u0000", rule.command()) + "\u0000" + rule.report();
        var key = UUID.nameUUIDFromBytes(command.getBytes(StandardCharsets.UTF_8)).toString();
        // A total of no lines is what an earlier release kept for a report without counts: measure again.
        var kept = baselines.find(context.repository(), change.baseCommit(), key).filter(found -> found.total() > 0);
        return kept.orElseGet(() -> {
            var total = measure(context, rule, new ChangeSet(change.baseCommit(), Patch.of(new byte[0])), "base")
                    .values().stream()
                    .reduce(new LineCount(0, 0), LineCount::plus);
            baselines.save(context.repository(), change.baseCommit(), key, total);
            return total;
        });
    }

    private Map<String, LineCount> measure(CheckContext context, CoverageRule rule, ChangeSet start, String what) {
        var verification = context.verification();
        var id = new SandboxId(
                new RunId(UUID.nameUUIDFromBytes(
                        (verification.id() + "/coverage/" + what).getBytes(StandardCharsets.UTF_8))),
                verification.attempts());
        return inSandbox(() -> {
            // A sandbox that an earlier attempt left, as a control plane that died does.
            for (int attempt = 1; attempt < verification.attempts(); attempt++) {
                cleanup.destroy(new SandboxId(id.runId(), attempt));
            }
            sandboxes.create(new SandboxSpec(id, context.repository(), start));
            var result = sandboxes.run(id, new Command(rule.command(), null, TIMEOUT, 100_000));
            if (result.timedOut()) {
                throw new BuildFailedException(
                        "The check 'coverage' took longer than 10 minutes", "the build took longer than 10 minutes");
            }
            if (result.exitCode() != 0) {
                // Without its output, which may hold secrets.
                var ended = "the build ended with exit code " + result.exitCode();
                throw new BuildFailedException("The check 'coverage' failed: " + ended, ended);
            }
            var report = sandboxes.readFile(id, rule.report()).orElseThrow(() -> new CheckBrokenException(
                    "The check 'coverage' found no report at " + rule.report()));
            return CoverageReports.read(rule.format(), report);
        }, id);
    }

    private <T> T inSandbox(Supplier<T> body, SandboxId id) {
        try {
            return body.get();
        } catch (SandboxException e) {
            if (e.reason() == Reason.REJECTED) {
                throw new CheckBrokenException("The check 'coverage' cannot run: " + e.getMessage());
            }
            throw new CheckUnavailableException("The check 'coverage' has no sandbox: " + e.getMessage(), e);
        } finally {
            cleanup.destroy(id);
        }
    }

    /** The changed files that hold code: not deleted, of a language of the format, and no tests. */
    private List<String> changedSources(CodeChange change, CoverageRule rule) {
        var files = PatchReader.read(change.patch())
                .orElseThrow(() -> new CheckBrokenException("The check 'coverage' cannot read the change"));
        return files.stream()
                .filter(file -> !file.deleted() && file.addedLines() > 0)
                .map(ChangedFile::path)
                .filter(path -> SOURCES.get(rule.format())
                        .contains(path.substring(path.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT)))
                .filter(path -> quality.tests().stream().noneMatch(test -> test.matches(path)))
                .toList();
    }

    /** Whether the path of a report, relative to a source folder or absolute, names this file of the repository. */
    private static boolean names(String reported, String path) {
        return path.equals(reported) || path.endsWith("/" + reported) || reported.endsWith("/" + path);
    }

    private static String percent(LineCount count) {
        return String.format(java.util.Locale.ROOT, "%.1f%%", count.percent());
    }

    private static Finding finding(
            Severity severity, String rule, String path, String problem, String consequence, String text) {
        var category = QualityCheck.TESTS.label();
        return new Finding(severity, category, rule, path, 0, problem, consequence,
                Fingerprints.of(category, rule, path, text));
    }

    /** The build ran and did not succeed; {@code what} says how, without its output. */
    private static class BuildFailedException extends CheckBrokenException {

        private final transient String what;

        BuildFailedException(String message, String what) {
            super(message);
            this.what = what;
        }
    }
}
