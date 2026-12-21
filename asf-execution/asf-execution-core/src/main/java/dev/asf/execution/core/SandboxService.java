package dev.asf.execution.core;

import dev.asf.execution.core.domain.model.Purpose;
import dev.asf.execution.core.domain.model.Scanner;
import dev.asf.execution.core.domain.model.RawResult;
import dev.asf.platform.kernel.Patch;
import dev.asf.execution.core.SandboxFailure.Reason;
import dev.asf.execution.core.domain.model.Changes;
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
            containers.start(name, image, base, egress);
            containers.upload(name, checkout);
            // The index remembers the timestamps and owners of the original files, which no longer match.
            git(name, null, 100_000, "update-index", "-q", "--refresh");
            if (start != null && start.patch().size() > 0) {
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
