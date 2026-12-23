package dev.asf.quality.core;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxPurpose;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.platform.kernel.ChangedFile;
import dev.asf.platform.kernel.PatchReader;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.Severity;
import dev.asf.quality.core.domain.model.CheckContext;
import dev.asf.quality.core.domain.model.CheckResult;
import dev.asf.quality.core.domain.model.Finding;
import dev.asf.quality.core.domain.model.QualityRules;
import dev.asf.quality.core.domain.port.FactoryCheck;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Scans a change for credentials, unsafe code and vulnerable or unwanted dependencies, in a sandbox of the image of
 * the scanners, without the help of an agent. The scanners report facts; this judges them: only what the change added
 * counts.
 */
public class ScanCheck implements FactoryCheck {

    private static final Set<QualityCheck> COVERED =
            Set.of(QualityCheck.SECRETS, QualityCheck.CODE, QualityCheck.DEPENDENCIES);
    private static final Duration TIMEOUT = Duration.ofMinutes(10);
    private static final int MAX_OUTPUT = 2_000_000;

    private final SandboxApi sandboxes;
    private final SandboxCleanup cleanup;
    private final QualityRules rules;
    private final Clock clock;

    public ScanCheck(SandboxApi sandboxes, SandboxCleanup cleanup, QualityRules rules, Clock clock) {
        this.sandboxes = sandboxes;
        this.cleanup = cleanup;
        this.rules = rules;
        this.clock = clock;
    }

    @Override
    public Set<QualityCheck> covers() {
        return COVERED;
    }

    @Override
    public CheckResult run(CheckContext context) {
        var requested = COVERED.stream()
                .filter(context.criteria().checks()::contains)
                .sorted()
                .toList();
        var change = context.change().filter(c -> c.patch().size() > 0).orElse(null);
        if (change == null) {
            return new CheckResult(List.of());
        }
        var files = PatchReader.read(change.patch())
                .orElseThrow(() -> new CheckBrokenException("The checks of the scanner cannot read the change"))
                .stream()
                .collect(Collectors.toMap(ChangedFile::path, file -> file));
        var document = scan(context, change, requested);
        requireComplete(document, requested);

        var findings = new ArrayList<Finding>();
        var unparsed = new HashSet<>(document.unparsed());
        if (requested.contains(QualityCheck.SECRETS)) {
            secrets(document, files, findings);
        }
        if (requested.contains(QualityCheck.CODE)) {
            code(document, files, findings);
            for (var path : unparsed) {
                findings.add(finding(Severity.LOW, QualityCheck.CODE, "not-fully-parsed", path, 0,
                        "The scanner could read this file only in part", "Unsafe code in it may be missed", ""));
            }
        }
        String data = null;
        if (requested.contains(QualityCheck.DEPENDENCIES)) {
            vulnerabilities(document, findings);
            dependencies(document, findings);
            unread(document, files, findings);
            data = document.vulnerabilityData();
            age(data, findings);
        }
        return new CheckResult(findings, List.of(), data);
    }

    private ScanDocument scan(CheckContext context, CodeChange change, List<QualityCheck> requested) {
        var verification = context.verification();
        var id = new SandboxId(
                new RunId(UUID.nameUUIDFromBytes(
                        (verification.id() + "/scan").getBytes(StandardCharsets.UTF_8))),
                verification.attempts());
        var arguments = new ArrayList<String>();
        arguments.add("asf-scan");
        requested.forEach(check -> arguments.add(check.label()));
        var names = requested.stream().map(check -> "'" + check.label() + "'").collect(Collectors.joining(", "));
        CommandResult result;
        try {
            removePrevious(verification, id);
            sandboxes.create(new SandboxSpec(
                    id,
                    context.repository(),
                    new ChangeSet(change.baseCommit(), change.patch(), change.threeWay()),
                    SandboxPurpose.SCAN));
            result = sandboxes.run(id, new Command(arguments, null, TIMEOUT, MAX_OUTPUT));
        } catch (SandboxException e) {
            if (e.reason() == Reason.REJECTED) {
                throw new CheckBrokenException("The checks " + names + " cannot run: " + e.getMessage());
            }
            throw new CheckUnavailableException("The checks " + names + " have no sandbox: " + e.getMessage(), e);
        } finally {
            cleanup.destroy(id);
        }
        if (result.timedOut()) {
            throw new CheckBrokenException("The checks " + names + " took longer than 10 minutes");
        }
        if (result.truncated()) {
            throw new CheckBrokenException("The result of the checks " + names + " was cut off");
        }
        if (result.exitCode() != 0) {
            throw new CheckBrokenException(
                    "The checks " + names + " failed: the scanner ended with exit code " + result.exitCode());
        }
        return ScanDocument.read(result.stdout());
    }

    /** The scan of an attempt that was lost, as a control plane that died leaves it, is removed as a run does. */
    private void removePrevious(dev.asf.quality.core.domain.model.Verification verification, SandboxId current) {
        for (int attempt = 1; attempt < verification.attempts(); attempt++) {
            cleanup.destroy(new SandboxId(current.runId(), attempt));
        }
    }

    /** A tool that failed, or a section that is not there, is never taken for a clean one. */
    private static void requireComplete(ScanDocument document, List<QualityCheck> requested) {
        if (!document.failed().isEmpty()) {
            throw new CheckBrokenException("A check of the scanner failed: " + document.failed().stream()
                    .map(failure -> failure.tool() + " (" + failure.reason() + ")")
                    .collect(Collectors.joining(", ")));
        }
        for (var check : requested) {
            var missing = switch (check) {
                case SECRETS -> document.secrets() == null;
                case CODE -> document.code() == null;
                case DEPENDENCIES -> document.vulnerabilities() == null || document.base() == null
                        || document.vulnerabilityData() == null;
                case TESTS, TEST_ONLY, COVERAGE_GAIN -> false;
            };
            if (missing) {
                throw new CheckBrokenException("The check '%s' of the scanner did not run".formatted(check.label()));
            }
        }
    }

    /** The text of the line that the change added there, or null if it added none. */
    private static String added(Map<String, ChangedFile> files, String path, int line) {
        var file = files.get(path);
        if (file == null) {
            return null;
        }
        return file.added().stream()
                .filter(added -> added.number() == line)
                .map(ChangedFile.Line::text)
                .findFirst()
                .orElse(null);
    }

    private static void secrets(ScanDocument document, Map<String, ChangedFile> files, List<Finding> findings) {
        for (var secret : document.secrets()) {
            var line = added(files, secret.path(), secret.line());
            if (line != null) {
                findings.add(finding(Severity.HIGH, QualityCheck.SECRETS, secret.rule(), secret.path(), secret.line(),
                        "A credential (" + secret.rule() + ")",
                        "Whoever reads the repository can use it", line));
            }
        }
    }

    private static void code(ScanDocument document, Map<String, ChangedFile> files, List<Finding> findings) {
        for (var found : document.code()) {
            var line = added(files, found.path(), found.line());
            // The rules also hold advice on style and correctness, which is for the reviewer.
            if (line == null || !found.category().equals("security")) {
                continue;
            }
            var severity = switch (found.severity()) {
                case "ERROR", "CRITICAL", "HIGH" -> Severity.HIGH;
                case "INFO", "LOW" -> Severity.LOW;
                default -> Severity.MEDIUM;
            };
            var name = found.rule().substring(found.rule().lastIndexOf('.') + 1);
            var weakness = found.weakness().isEmpty() ? "" : " (" + found.weakness() + ")";
            findings.add(finding(severity, QualityCheck.CODE, found.rule(), found.path(), found.line(),
                    "Unsafe code: " + name + weakness, "An attacker may be able to abuse it", line));
        }
    }

    /** Only of packages that the change adds or moves to another version. */
    private static void vulnerabilities(ScanDocument document, List<Finding> findings) {
        var before = document.base().stream()
                .map(d -> d.ecosystem() + " " + d.name() + " " + d.version())
                .collect(Collectors.toSet());
        for (var found : document.vulnerabilities()) {
            var key = found.ecosystem() + " " + found.name() + " " + found.version();
            if (before.contains(key)) {
                continue;
            }
            var severity = switch (found.severity()) {
                case "critical", "high" -> Severity.HIGH;
                case "low" -> Severity.LOW;
                default -> Severity.MEDIUM;
            };
            findings.add(finding(severity, QualityCheck.DEPENDENCIES, found.id(), found.path(), 0,
                    "%s@%s has the known vulnerability %s of severity %s"
                            .formatted(found.name(), found.version(), found.id(), found.severity()),
                    "What the vulnerability allows is possible in this software", key));
        }
    }

    /** Each new package, with where it comes from and under which licence. */
    private void dependencies(ScanDocument document, List<Finding> findings) {
        var before = document.base().stream()
                .map(d -> d.ecosystem() + " " + d.name())
                .collect(Collectors.toSet());
        var told = new HashMap<String, Boolean>();
        for (var dependency : document.change()) {
            var name = dependency.ecosystem() + " " + dependency.name();
            var from = name + " " + dependency.version() + " " + dependency.source();
            if (before.contains(name) || told.put(from, true) != null) {
                continue;
            }
            var source = dependency.source();
            var licence = dependency.licence();
            Severity severity;
            if (!source.isEmpty() && !rules.dependencies().registries().contains(source)) {
                severity = Severity.HIGH;
            } else if (source.isEmpty() || !rules.dependencies().licences().contains(licence)) {
                severity = Severity.MEDIUM;
            } else {
                severity = Severity.LOW;
            }
            findings.add(finding(severity, QualityCheck.DEPENDENCIES, "new-dependency", dependency.path(), 0,
                    "New dependency %s%s from %s, licence %s".formatted(
                            dependency.name(),
                            dependency.version().isEmpty() ? "" : "@" + dependency.version(),
                            source.isEmpty() ? "an unknown source" : source,
                            licence.isEmpty() ? "unknown" : licence),
                    "Code of others that the software now runs", from));
        }
    }

    /** Build files of ecosystems without a reader, whose new packages therefore have an unknown source. */
    private static void unread(ScanDocument document, Map<String, ChangedFile> files, List<Finding> findings) {
        for (var path : document.unread()) {
            var file = files.get(path);
            if (file != null && file.addedLines() > 0) {
                var text = file.added().stream().map(ChangedFile.Line::text).collect(Collectors.joining("\n"));
                findings.add(finding(Severity.MEDIUM, QualityCheck.DEPENDENCIES, "unknown-source", path, 0,
                        "Dependencies may have been added here, and their source and licence are unknown",
                        "Nothing checked where this code comes from", text));
            }
        }
    }

    private void age(String date, List<Finding> findings) {
        LocalDate built;
        try {
            built = LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            throw new CheckBrokenException("The check 'dependencies' has no date of its vulnerability data");
        }
        var age = Duration.between(built.atStartOfDay(ZoneOffset.UTC).toInstant(), clock.instant());
        if (age.compareTo(rules.maxVulnerabilityDataAge()) > 0) {
            findings.add(finding(Severity.MEDIUM, QualityCheck.DEPENDENCIES, "old-vulnerability-data", "", 0,
                    String.format(Locale.ROOT, "The vulnerability data is of %s", date),
                    "Vulnerabilities that became known since are missed: build the scanner image again", date));
        }
    }

    private static Finding finding(
            Severity severity,
            QualityCheck check,
            String rule,
            String path,
            int line,
            String problem,
            String consequence,
            String text) {
        return new Finding(severity, check.label(), rule, path, line, problem, consequence,
                Fingerprints.of(check.label(), rule, path, text));
    }
}
