package dev.asf.execution.core;

import dev.asf.execution.core.domain.model.Purpose;
import dev.asf.execution.core.domain.model.Scanner;
import dev.asf.execution.core.domain.model.RawResult;
import dev.asf.platform.kernel.Patch;
import dev.asf.execution.core.SandboxFailure.Reason;
import dev.asf.execution.core.domain.model.Application;
import dev.asf.execution.core.domain.model.Changes;
import dev.asf.execution.core.domain.model.Merge;
import dev.asf.execution.core.domain.model.EgressRecord;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.ProgramResult;
import dev.asf.execution.core.domain.model.Repository;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import dev.asf.execution.core.domain.port.SourceControl;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** What can be done with a sandbox. {@code repositoryName} is a name from the configuration, never a URL. */
public class SandboxService {

    private static final Duration GIT_TIMEOUT = Duration.ofMinutes(2);
    /** The largest change that is taken from a sandbox, unless configured otherwise. */
    public static final int DEFAULT_MAX_CHANGE_BYTES = 20 * 1024 * 1024;

    private static final int MAX_OUTPUT_BYTES = 2_000_000;
    private static final Duration MAX_TIMEOUT = Duration.ofMinutes(10);

    private final Map<String, Repository> repositories;
    private final SourceControl sourceControl;
    private final ContainerRuntime containers;

    private final int maxChangeBytes;
    private final Scanner scanner;
    private final Previews previews;

    public SandboxService(
            Map<String, Repository> repositories, SourceControl sourceControl, ContainerRuntime containers) {
        this(repositories, sourceControl, containers, DEFAULT_MAX_CHANGE_BYTES);
    }

    public SandboxService(
            Map<String, Repository> repositories,
            SourceControl sourceControl,
            ContainerRuntime containers,
            int maxChangeBytes) {
        this(repositories, sourceControl, containers, maxChangeBytes, Scanner.NONE);
    }

    public SandboxService(
            Map<String, Repository> repositories,
            SourceControl sourceControl,
            ContainerRuntime containers,
            int maxChangeBytes,
            Scanner scanner) {
        this(repositories, sourceControl, containers, maxChangeBytes, scanner, Previews.NONE);
    }

    public SandboxService(
            Map<String, Repository> repositories,
            SourceControl sourceControl,
            ContainerRuntime containers,
            int maxChangeBytes,
            Scanner scanner,
            Previews previews) {
        this.previews = previews;
        this.scanner = scanner;
        this.maxChangeBytes = maxChangeBytes;
        this.repositories = Map.copyOf(repositories);
        this.sourceControl = sourceControl;
        this.containers = containers;
    }

    public List<String> repositoryNames() {
        return repositories.keySet().stream().sorted().toList();
    }

    public void create(SandboxKey key, String repositoryName, Changes start) {
        create(key, repositoryName, start, Purpose.WORK);
    }

    public void create(SandboxKey key, String repositoryName, Changes start, Purpose purpose) {
        create(key, repositoryName, start, purpose, null);
    }

    /** {@code merge}, if not null, is merged into {@code start}, and what conflicts stays in the files as markers. */
    public void create(SandboxKey key, String repositoryName, Changes start, Purpose purpose, Merge merge) {
        create(key, repositoryName, start, purpose, merge, null);
    }

    /** {@code application} belongs to the purpose {@code PREVIEW}, and only to it. */
    public void create(
            SandboxKey key,
            String repositoryName,
            Changes start,
            Purpose purpose,
            Merge merge,
            Application application) {
        if ((purpose == Purpose.PREVIEW) != (application != null)) {
            throw new SandboxFailure(Reason.REJECTED, "A sandbox for a preview, and no other, has an application");
        }
        if (application != null) {
            if (application.port() < 1 || application.port() > 65535) {
                throw new SandboxFailure(Reason.REJECTED, "Not a port: " + application.port());
            }
            if (application.lifetime() == null || !application.lifetime().isPositive()) {
                throw new SandboxFailure(Reason.REJECTED, "A sandbox needs a lifetime");
            }
            if (previews.doorImage() == null || previews.doorImage().isBlank()) {
                throw new SandboxFailure(
                        Reason.REJECTED,
                        "No image is configured for the way to an application: set ASF_SANDBOX_EGRESS_PROXY_IMAGE");
            }
            if (application.lifetime().compareTo(previews.maxLifetime()) > 0) {
                application = new Application(application.port(), previews.maxLifetime());
            }
        }
        if (merge != null && (start == null || start.threeWay() || purpose != Purpose.WORK)) {
            throw new SandboxFailure(
                    Reason.REJECTED, "A merge needs a plain change to start from, in a sandbox for work");
        }
        var repository = repositories.get(repositoryName);
        if (repository == null) {
            throw new SandboxFailure(
                    Reason.REJECTED, "Repository '%s' is not configured".formatted(repositoryName));
        }
        var image = repository.image();
        var egress = repository.egress();
        if (purpose == Purpose.SCAN) {
            if (scanner.image() == null) {
                throw new SandboxFailure(
                        Reason.REJECTED, "No image of the scanners is configured: set ASF_SANDBOX_SCANNER_IMAGE");
            }
            image = scanner.image();
            egress = scanner.egress();
        }
        var name = key.toString();
        containers.remove(name);
        Path checkout = null;
        try {
            checkout = Files.createTempDirectory("asf-checkout-");
            var base = sourceControl.checkout(repository.url(), start == null ? null : start.baseCommit(), checkout);
            if (application == null) {
                containers.start(name, image, base, egress);
            } else {
                containers.startPreview(name, image, base, egress, application);
            }
            containers.upload(name, checkout);
            // The index remembers the timestamps and owners of the original files, which no longer match.
            git(name, null, 100_000, "update-index", "-q", "--refresh");
            if (merge != null) {
                merge(name, base, start.patch(), merge);
            } else if (start != null && start.patch().size() > 0) {
                apply(name, start.patch(), start.threeWay());
            }
        } catch (IOException e) {
            throw new SandboxFailure(Reason.UNAVAILABLE, "Could not prepare the checkout", e);
        } catch (RuntimeException e) {
            containers.remove(name);
            throw e;
        } finally {
            delete(checkout);
        }
    }

    /**
     * A three-way merge of whole states, as patches with a common part do not fit on top of each other. The commits
     * are only for Git: HEAD ends at the base commit, with the result staged as after {@link #apply}.
     */
    private void merge(String name, String base, Patch ours, Merge merge) {
        var ancestor = commit(name, base, base, merge.ancestor());
        var theirs = commit(name, base, ancestor, merge.theirs());
        var start = commit(name, base, base, ours);
        succeed(name, "reset", "--hard", "-q", start);
        var picked = git(name, null, 100_000, identified("cherry-pick", "--no-commit", theirs));
        if (picked.exitCode() != 0 && !conflicted(name)) {
            throw new SandboxFailure(Reason.REJECTED, "Could not merge the changes: " + picked.stderr());
        }
        // Not "git reset --soft", which refuses while there are conflicts.
        succeed(name, "update-ref", "HEAD", base);
    }

    /** A commit of the state that {@code patch} makes of the base commit. */
    private String commit(String name, String base, String parent, Patch patch) {
        succeed(name, "reset", "--hard", "-q", base);
        if (patch.size() > 0) {
            apply(name, patch, false);
        }
        var tree = succeed(name, "write-tree");
        return succeed(name, identified("commit-tree", tree, "-p", parent, "-m", "state"));
    }

    private static String[] identified(String... arguments) {
        var command = new ArrayList<>(List.of("-c", "user.name=asf", "-c", "user.email=asf@localhost"));
        command.addAll(List.of(arguments));
        return command.toArray(String[]::new);
    }

    private String succeed(String name, String... arguments) {
        var result = git(name, null, 100_000, arguments);
        if (result.exitCode() != 0) {
            throw new SandboxFailure(Reason.REJECTED, "Could not merge the changes: " + result.stderr());
        }
        return result.stdout().strip();
    }

    /** The files that a merge left in conflict, sorted. Collecting the changes stages them, and they are gone. */
    public List<String> conflicts(SandboxKey key) {
        var result = git(key.toString(), null, MAX_OUTPUT_BYTES, "ls-files", "--unmerged", "-z");
        if (result.exitCode() != 0) {
            throw new SandboxFailure(Reason.REJECTED, "Could not read the conflicts: " + result.stderr());
        }
        // Up to three entries for a file: "<mode> <object> <stage>\t<path>".
        return Arrays.stream(result.stdout().split("\0"))
                .filter(entry -> entry.contains("\t"))
                .map(entry -> entry.substring(entry.indexOf('\t') + 1))
                .distinct()
                .sorted()
                .toList();
    }

    /**
     * Staged, so that "git diff HEAD" shows the changes of the earlier stages, new files included. With
     * {@code threeWay}, a change that conflicts leaves its markers in the files and the conflict in the index,
     * instead of failing.
     */
    private void apply(String name, Patch patch, boolean threeWay) {
        var arguments = new ArrayList<>(List.of("apply", "--index", "--whitespace=nowarn"));
        if (threeWay) {
            arguments.add("--3way");
        }
        arguments.add("-");
        var result = gitRaw(name, patch.bytes(), 100_000, arguments.toArray(String[]::new));
        if (result.exitCode() != 0 && !(threeWay && conflicted(name))) {
            throw new SandboxFailure(Reason.REJECTED, "Could not apply earlier changes: " + result.stderr());
        }
    }

    /** Whether the index holds unmerged files, which is how "git apply --3way" reports conflicts. */
    private boolean conflicted(String name) {
        var result = git(name, null, 100_000, "ls-files", "--unmerged");
        return result.exitCode() == 0 && !result.stdout().isBlank();
    }

    public ProgramResult run(SandboxKey key, Program command) {
        var timeout = command.timeout().compareTo(MAX_TIMEOUT) > 0 ? MAX_TIMEOUT : command.timeout();
        var name = key.toString();
        var result = containers.run(
                name,
                new Program(
                        command.arguments(),
                        command.stdin(),
                        timeout,
                        Math.min(command.maxOutputBytes(), MAX_OUTPUT_BYTES)));
        // Records that cannot be read now stay in the proxy and come with the next result or with egress().
        List<EgressRecord> egress;
        try {
            egress = containers.egress(name);
        } catch (SandboxFailure _) {
            egress = List.of();
        }
        return new ProgramResult(
                result.exitCode(), result.stdout(), result.stderr(), result.truncated(), result.timedOut(), egress);
    }

    /** Prints the file that a path names, if it is a file inside the workspace; else exits with 3 or 4. */
    private static final String READ = """
            cd "$2" || exit 3
            file=$(realpath -- "$1" 2>/dev/null) || exit 3
            case "$file" in "$(pwd -P)"/*) ;; *) exit 4 ;; esac
            [ -f "$file" ] || exit 3
            exec cat -- "$file"
            """;

    /**
     * The content of a file of the workspace, byte for byte, or empty if there is none. {@code path} is relative to
     * the repository; a link that leads out of the workspace is refused like a path that does.
     */
    public Optional<byte[]> readFile(SandboxKey key, String path) {
        if (path == null || path.isBlank() || path.startsWith("/") || path.indexOf('\0') >= 0
                || Arrays.asList(path.split("/")).contains("..")) {
            throw new SandboxFailure(Reason.REJECTED, "Not a path inside the workspace: " + path);
        }
        var result = containers.runRaw(
                key.toString(),
                List.of("sh", "-c", READ, "sh", path, ContainerRuntime.WORKSPACE),
                null,
                GIT_TIMEOUT,
                maxChangeBytes);
        switch (result.exitCode()) {
            case 0 -> {}
            case 3 -> {
                return Optional.empty();
            }
            case 4 -> throw new SandboxFailure(Reason.REJECTED, "The path leaves the workspace: " + path);
            default -> throw new SandboxFailure(Reason.REJECTED, "Could not read " + path + ": " + result.stderr());
        }
        if (result.truncated()) {
            throw new SandboxFailure(Reason.REJECTED, "The file is larger than " + size(maxChangeBytes));
        }
        return Optional.of(result.stdout());
    }

    /** The requests that left the sandbox and were not returned with a command. */
    public List<EgressRecord> egress(SandboxKey key) {
        return containers.egress(key.toString());
    }

    public Optional<Changes> changes(SandboxKey key) {
        var name = key.toString();
        try {
            return containers.baseCommit(name).map(base -> new Changes(base, diff(name, base)));
        } catch (SandboxFailure e) {
            // The sandbox can end while it is being read, and then any of the commands above fails.
            if (containers.baseCommit(name).isEmpty()) {
                return Optional.empty();
            }
            throw e;
        }
    }

    /** Git runs inside the sandbox, because the agent may have tampered with the repository's Git settings. */
    private Patch diff(String name, String base) {
        var add = git(name, null, 100_000, "add", "--all");
        if (add.exitCode() != 0) {
            throw new SandboxFailure(Reason.REJECTED, "Could not collect the changes: " + add.stderr());
        }
        var diff = gitRaw(
                name, null, maxChangeBytes,
                "diff", "--cached", "--binary", "--no-color", "--no-ext-diff", "--no-textconv", "--no-renames",
                "--src-prefix=a/", "--dst-prefix=b/", base);
        if (diff.exitCode() != 0) {
            throw new SandboxFailure(Reason.REJECTED, "Could not collect the changes: " + diff.stderr());
        }
        if (diff.truncated()) {
            throw new SandboxFailure(Reason.REJECTED, "The changes are larger than " + size(maxChangeBytes));
        }
        return Patch.of(diff.stdout());
    }

    private static String size(int bytes) {
        var megabyte = 1024 * 1024;
        return bytes % megabyte == 0 ? bytes / megabyte + " MB" : bytes + " bytes";
    }

    private RawResult gitRaw(String name, byte[] stdin, int maxOutputBytes, String... arguments) {
        return containers.runRaw(name, gitCommand(arguments), stdin, GIT_TIMEOUT, maxOutputBytes);
    }

    private static List<String> gitCommand(String... arguments) {
        var command = new ArrayList<>(List.of("git", "-C", ContainerRuntime.WORKSPACE));
        command.addAll(List.of(arguments));
        return command;
    }

    private ProgramResult git(String name, String stdin, int maxOutputBytes, String... arguments) {
        return containers.run(name, new Program(gitCommand(arguments), stdin, GIT_TIMEOUT, maxOutputBytes));
    }

    public void destroy(SandboxKey key) {
        containers.remove(key.toString());
    }

    private static void delete(Path directory) {
        if (directory == null) {
            return;
        }
        try (var files = Files.walk(directory)) {
            for (var file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(file);
            }
        } catch (IOException _) {
            // A leftover checkout in the temporary directory does no harm.
        }
    }
}
