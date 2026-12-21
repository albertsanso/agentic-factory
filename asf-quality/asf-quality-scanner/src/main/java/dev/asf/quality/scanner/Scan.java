package dev.asf.quality.scanner;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.UnaryOperator;

/**
 * Scans what a change added or modified: the files of the checkout whose change is staged against {@code HEAD}. The
 * tools run on a copy, in which the files that would configure them are renamed, so that the change can switch off no
 * scan; renamed, not left out, so that a secret in one is still found.
 */
final class Scan {

    /** Where the image keeps the tools, their rules and data. */
    record Installation(Path gitleaks, Path opengrep, Path osvScanner, Path rules, Path vulnerabilities, Path date) {

        static Installation of(Path root) {
            return new Installation(
                    root.resolve("bin/gitleaks"),
                    root.resolve("bin/opengrep"),
                    root.resolve("bin/osv-scanner"),
                    root.resolve("rules"),
                    root.resolve("db"),
                    root.resolve("data-date"));
        }
    }

    static final Set<String> CHECKS = Set.of("secrets", "code", "dependencies");

    private static final Set<String> SETTINGS_FILES =
            Set.of(".gitleaks.toml", ".gitleaksignore", ".semgrepignore", "osv-scanner.toml");
    private static final String RENAMED = ".asf-scanned";
    private static final Duration TIMEOUT = Duration.ofMinutes(8);

    private final Installation installation;
    private final Path repository;
    private final Path work;
    /** Whether the scan may reach the network through a proxy, which the operator allows for licences. */
    private final boolean online;

    Scan(Installation installation, Path repository, Path work, boolean online) {
        this.installation = installation;
        this.repository = repository;
        this.work = work;
        this.online = online;
    }

    /** One file that the change adds or modifies or deletes. */
    private record Changed(char status, String path) {}

    Document run(Set<String> checks) {
        var changed = changed();
        var copy = work.resolve("copy");
        copy(changed, copy);

        var failed = new ArrayList<Document.Failure>();
        List<Document.Secret> secrets = null;
        List<Document.Code> code = null;
        List<Document.Vulnerability> vulnerabilities = null;
        Document.Dependencies dependencies = null;
        List<String> unread = List.of();
        List<String> unparsed = List.of();
        String date = null;

        UnaryOperator<String> paths = path -> original(copy, path);
        if (checks.contains("secrets")) {
            try {
                secrets = secrets(copy, paths);
            } catch (ToolFailure e) {
                failed.add(new Document.Failure("gitleaks", e.getMessage()));
            }
        }
        if (checks.contains("code")) {
            try {
                var found = code(copy, paths);
                code = found.findings();
                unparsed = found.unparsed();
            } catch (ToolFailure e) {
                failed.add(new Document.Failure("opengrep", e.getMessage()));
            }
        }
        if (checks.contains("dependencies")) {
            Map<String, String> licences = Map.of();
            try {
                var manifests = changed.stream()
                        .filter(file -> file.status() != 'D')
                        .map(Changed::path)
                        .filter(path -> BuildFiles.isPom(path) || BuildFiles.isLock(path))
                        .toList();
                var output = osv(copy, manifests);
                vulnerabilities = output == null ? List.of() : Outputs.vulnerabilities(output, paths);
                licences = output == null || !online ? Map.of() : Outputs.licences(output);
                date = Files.readString(installation.date()).strip();
            } catch (ToolFailure e) {
                failed.add(new Document.Failure("osv-scanner", e.getMessage()));
            } catch (IOException e) {
                failed.add(new Document.Failure("osv-scanner", "the date of the vulnerability data cannot be read"));
            }
            try {
                dependencies = dependencies(changed, licences);
                unread = changed.stream()
                        .filter(file -> file.status() != 'D' && BuildFiles.isUnread(file.path()))
                        .map(Changed::path)
                        .toList();
            } catch (ToolFailure e) {
                failed.add(new Document.Failure("build files", e.getMessage()));
            }
        }
        return new Document(
                Document.FORMAT, date, failed, secrets, code, vulnerabilities, dependencies, unread, unparsed);
    }

    private List<Changed> changed() {
        var output = new String(
                git("diff", "--cached", "--name-status", "--no-renames", "-z", "HEAD"), StandardCharsets.UTF_8);
        var parts = output.split("\0");
        var changed = new ArrayList<Changed>();
        for (int i = 0; i + 1 < parts.length; i += 2) {
            changed.add(new Changed(parts[i].charAt(0), parts[i + 1]));
        }
        return changed;
    }

    private void copy(List<Changed> changed, Path copy) {
        try {
            Files.createDirectories(copy);
            for (var file : changed) {
                var from = repository.resolve(file.path());
                // Links and submodules hold no content of their own to scan.
                if (file.status() == 'D' || !Files.isRegularFile(from, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                var name = BuildFiles.name(file.path());
                var to = copy.resolve(SETTINGS_FILES.contains(name) ? file.path() + RENAMED : file.path());
                Files.createDirectories(to.getParent());
                Files.copy(from, to);
            }
            // Without it Opengrep leaves out folders such as test/ on its own.
            Files.writeString(copy.resolve(".semgrepignore"), "");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String original(Path copy, String path) {
        var relative = path.startsWith(copy + "/") ? path.substring(copy.toString().length() + 1) : path;
        if (relative.startsWith("./")) {
            relative = relative.substring(2);
        }
        return relative.endsWith(RENAMED) ? relative.substring(0, relative.length() - RENAMED.length()) : relative;
    }

    private List<Document.Secret> secrets(Path copy, UnaryOperator<String> paths) {
        var report = work.resolve("gitleaks.json");
        run("gitleaks", copy, Map.of(), Set.of(0),
                installation.gitleaks().toString(), "dir", ".", "--report-format", "json", "--report-path",
                report.toString(), "--redact", "--ignore-gitleaks-allow", "--exit-code", "0", "--no-banner");
        return Outputs.gitleaks(read("gitleaks", report), paths);
    }

    private Outputs.Opengrep code(Path copy, UnaryOperator<String> paths) {
        var report = work.resolve("opengrep.json");
        run("opengrep", copy, Map.of(), Set.of(0),
                installation.opengrep().toString(), "scan", "-f", installation.rules().toString(),
                "--json-output=" + report, "--disable-nosem", "--no-git-ignore", "--disable-version-check",
                "--max-target-bytes=0", "--quiet", ".");
        var prefix = installation.rules().toString().substring(1).replace('/', '.') + ".";
        return Outputs.opengrep(read("opengrep", report), prefix, paths);
    }

    /** The report of OSV-Scanner about the build files, or null if the change has none. */
    private byte[] osv(Path copy, List<String> manifests) {
        if (manifests.isEmpty()) {
            return null;
        }
        var report = work.resolve("osv.json");
        try {
            var settings = Files.writeString(work.resolve("osv.toml"), "");
            var command = new ArrayList<>(List.of(
                    installation.osvScanner().toString(), "scan", "source", "--offline-vulnerabilities",
                    "--no-resolve", "--all-packages", "--config", settings.toString(), "--format", "json",
                    "--output-file", report.toString()));
            // Licences come from deps.dev, which learns the names of the packages.
            command.add(online ? "--licenses" : "--offline");
            manifests.forEach(path -> {
                command.add("-L");
                command.add(path);
            });
            // 1 says that there are findings, 128 that no package was found.
            var exit = run("osv-scanner", copy,
                    Map.of("OSV_SCANNER_LOCAL_DB_CACHE_DIRECTORY", installation.vulnerabilities().toString()),
                    Set.of(0, 1, 128), command.toArray(String[]::new));
            return exit == 128 ? null : read("osv-scanner", report);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Document.Dependencies dependencies(List<Changed> changed, Map<String, String> licences) {
        var base = new ArrayList<Document.Dependency>();
        var change = new ArrayList<Document.Dependency>();
        for (var file : changed) {
            var path = file.path();
            if (!BuildFiles.isPom(path) && !BuildFiles.isLock(path)) {
                continue;
            }
            if (file.status() != 'A') {
                base.addAll(read(path, git("show", "HEAD:" + path)));
            }
            if (file.status() != 'D') {
                try {
                    change.addAll(read(path, Files.readAllBytes(repository.resolve(path))));
                } catch (IOException e) {
                    throw new ToolFailure("the change of " + path + " cannot be read");
                }
            }
        }
        var licensed = change.stream()
                .map(d -> {
                    var licence = licences.get(d.ecosystem() + " " + d.name() + " " + d.version());
                    return d.licence().isEmpty() && licence != null
                            ? new Document.Dependency(
                                    d.path(), d.ecosystem(), d.name(), d.version(), d.source(), licence)
                            : d;
                })
                .toList();
        return new Document.Dependencies(base, licensed);
    }

    private static List<Document.Dependency> read(String path, byte[] content) {
        return BuildFiles.isPom(path) ? BuildFiles.pom(path, content) : BuildFiles.lock(path, content);
    }

    private byte[] git(String... arguments) {
        var command = new ArrayList<>(List.of("git", "-C", repository.toString()));
        command.addAll(List.of(arguments));
        try {
            var process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            var output = process.getInputStream().readAllBytes();
            if (process.waitFor() != 0) {
                throw new IllegalStateException("git " + arguments[0] + " failed");
            }
            return output;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The exit code, one of {@code expected}. What the tool prints is discarded, as it may quote the files. */
    private int run(
            String tool, Path directory, Map<String, String> environment, Set<Integer> expected, String... command) {
        try {
            var builder = new ProcessBuilder(command)
                    .directory(directory.toFile())
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD);
            var variables = new LinkedHashMap<>(environment);
            variables.put("HOME", work.toString());
            builder.environment().keySet().removeIf(name -> name.startsWith("GITLEAKS_"));
            builder.environment().putAll(variables);
            var process = builder.start();
            if (!process.waitFor(TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new ToolFailure(tool + " took too long");
            }
            if (!expected.contains(process.exitValue())) {
                throw new ToolFailure(tool + " ended with exit code " + process.exitValue());
            }
            return process.exitValue();
        } catch (IOException e) {
            throw new ToolFailure(tool + " cannot be started");
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] read(String tool, Path report) {
        try {
            return Files.readAllBytes(report);
        } catch (IOException e) {
            throw new ToolFailure(tool + " wrote no result");
        }
    }
}
