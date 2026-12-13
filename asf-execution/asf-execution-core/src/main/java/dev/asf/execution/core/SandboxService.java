package dev.asf.execution.core;

import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class SandboxService implements SandboxApi {

    private static final Duration GIT_TIMEOUT = Duration.ofMinutes(2);
    private static final int MAX_PATCH_BYTES = 5_000_000;
    private static final int MAX_OUTPUT_BYTES = 2_000_000;
    private static final Duration MAX_TIMEOUT = Duration.ofMinutes(10);

    private final Map<String, Repository> repositories;
    private final SourceControl sourceControl;
    private final ContainerRuntime containers;

    public SandboxService(
            Map<String, Repository> repositories, SourceControl sourceControl, ContainerRuntime containers) {
        this.repositories = Map.copyOf(repositories);
        this.sourceControl = sourceControl;
        this.containers = containers;
    }

    @Override
    public void create(SandboxSpec spec) {
        var repository = repositories.get(spec.repository());
        if (repository == null) {
            throw new SandboxException(
                    Reason.REJECTED, "Repository '%s' is not configured".formatted(spec.repository()));
        }
        var name = spec.id().toString();
        containers.remove(name);
        Path checkout = null;
        try {
            checkout = Files.createTempDirectory("asf-checkout-");
            var start = spec.start();
            var base = sourceControl.checkout(repository.url(), start == null ? null : start.baseCommit(), checkout);
            containers.start(name, repository.image(), base);
            containers.upload(name, checkout);
            // The index remembers the timestamps and owners of the original files, which no longer match.
            git(name, null, 100_000, "update-index", "-q", "--refresh");
            if (start != null && !start.patch().isEmpty()) {
                apply(name, start.patch());
            }
        } catch (IOException e) {
            throw new SandboxException(Reason.UNAVAILABLE, "Could not prepare the checkout", e);
        } catch (RuntimeException e) {
            containers.remove(name);
            throw e;
        } finally {
            delete(checkout);
        }
    }

    /** Staged, so that "git diff HEAD" shows the changes of the earlier stages, new files included. */
    private void apply(String name, String patch) {
        var result = git(name, patch, 100_000, "apply", "--index", "--whitespace=nowarn", "-");
        if (result.exitCode() != 0) {
            throw new SandboxException(Reason.REJECTED, "Could not apply earlier changes: " + result.stderr());
        }
    }

    @Override
    public CommandResult run(SandboxId id, Command command) {
        var timeout = command.timeout().compareTo(MAX_TIMEOUT) > 0 ? MAX_TIMEOUT : command.timeout();
        return containers.run(
                id.toString(),
                new Command(
                        command.arguments(),
                        command.stdin(),
                        timeout,
                        Math.min(command.maxOutputBytes(), MAX_OUTPUT_BYTES)));
    }

    @Override
    public Optional<ChangeSet> changes(SandboxId id) {
        var name = id.toString();
        try {
            return containers.baseCommit(name).map(base -> new ChangeSet(base, diff(name, base)));
        } catch (SandboxException e) {
            // The sandbox can end while it is being read, and then any of the commands above fails.
            if (containers.baseCommit(name).isEmpty()) {
                return Optional.empty();
            }
            throw e;
        }
    }

    /** Git runs inside the sandbox, because the agent may have tampered with the repository's Git settings. */
    private String diff(String name, String base) {
        var add = git(name, null, 100_000, "add", "--all");
        if (add.exitCode() != 0) {
            throw new SandboxException(Reason.REJECTED, "Could not collect the changes: " + add.stderr());
        }
        var diff = git(
                name, null, MAX_PATCH_BYTES,
                "diff", "--cached", "--binary", "--no-color", "--no-ext-diff", "--no-textconv", "--no-renames",
                "--src-prefix=a/", "--dst-prefix=b/", base);
        if (diff.exitCode() != 0) {
            throw new SandboxException(Reason.REJECTED, "Could not collect the changes: " + diff.stderr());
        }
        if (diff.truncated()) {
            throw new SandboxException(Reason.REJECTED, "The changes are larger than 5 MB");
        }
        if (diff.stdout().indexOf('\uFFFD') >= 0) {
            throw new SandboxException(Reason.REJECTED, "The changes contain text that is not valid UTF-8");
        }
        return diff.stdout();
    }

    private CommandResult git(String name, String stdin, int maxOutputBytes, String... arguments) {
        var command = new ArrayList<>(List.of("git", "-C", ContainerRuntime.WORKSPACE));
        command.addAll(List.of(arguments));
        return containers.run(name, new Command(command, stdin, GIT_TIMEOUT, maxOutputBytes));
    }

    @Override
    public void destroy(SandboxId id) {
        containers.remove(id.toString());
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
