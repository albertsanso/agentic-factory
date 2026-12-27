package dev.asf.toolgateway.adapter.sandbox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.execution.adapter.docker.DockerRuntime;
import dev.asf.execution.adapter.docker.DockerRuntime.Limits;
import dev.asf.execution.adapter.process.GitSourceControl;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.EgressRequest;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.execution.core.SandboxService;
import dev.asf.execution.core.domain.model.Changes;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.Repository;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.RunId;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Reads the repository of a run from a real container, of the tool that ASF_CONTAINER_CLI names. Without it:
 * Docker, or Podman if that is what is installed.
 */
class SandboxRunSourcesIT {

    private static final String IMAGE = "docker.io/library/maven:3-eclipse-temurin-25";

    @TempDir
    Path repository;

    @Test
    void readsTheCommitWithoutTheChangeAndChangesNothing() throws Exception {
        var latin1 = new byte[] {'c', 'a', 'f', (byte) 0xE9, '\n'};
        Files.writeString(repository.resolve("AGENTS.md"), "Rules before.\n");
        Files.createDirectories(repository.resolve("módulo uno"));
        Files.writeString(repository.resolve("módulo uno/AGENTS.md"), "Règles du módulo.\nWithout an end of line");
        Files.writeString(repository.resolve("módulo uno/CLAUDE.md"), "");
        Files.write(repository.resolve("latin1.txt"), latin1);
        Files.createSymbolicLink(repository.resolve("CLAUDE.md"), Path.of("/etc/passwd"));
        host("git", "init", "-q");
        host("git", "add", ".");
        host("git", "-c", "user.name=t", "-c", "user.email=t@localhost", "commit", "-qm", "first");
        var head = host("git", "rev-parse", "HEAD").strip();
        Files.writeString(repository.resolve("AGENTS.md"), "Rules after.\n");
        Files.writeString(repository.resolve("added file.txt"), "new\n");
        host("git", "add", "-N", "added file.txt");
        var patch = host("git", "diff", "--binary", "HEAD");
        host("git", "reset", "-q", "--hard");

        var service = new SandboxService(
                Map.of("demo", new Repository(repository.toString(), IMAGE, List.of())),
                new GitSourceControl(),
                new DockerRuntime(cli(), new Limits("256m", "1", 100, "64m", Duration.ofMinutes(10)), isolation()));
        var sandboxes = sandboxes(service);
        var start = new CodeChange(head, Patch.of(patch.getBytes(StandardCharsets.UTF_8)), false);
        var workspace = new Workspace(access(start), sandboxes);
        var id = new SandboxId(new RunId(UUID.randomUUID()), 1);
        var grant = new RunGrant(
                id.runId(), 1, "coder", "demo",
                new dev.asf.agentexecution.api.ChangeReference(head, "0".repeat(64), false),
                false, List.of(), 500, List.of(), 1_000, "token");
        try {
            var source = new SandboxRunSources(workspace).open(grant);
            var before = state(workspace, grant);

            assertEquals(head, source.commit());
            assertEquals(Set.of("AGENTS.md", "added file.txt"), source.changedPaths());
            assertEquals(
                    Set.of("AGENTS.md", "latin1.txt", "módulo uno/AGENTS.md", "módulo uno/CLAUDE.md"),
                    Set.copyOf(source.files()));
            var files = source.read(source.files());
            assertEquals("Rules before.\n", files.get("AGENTS.md").text());
            assertEquals("Règles du módulo.\nWithout an end of line", files.get("módulo uno/AGENTS.md").text());
            assertEquals("", files.get("módulo uno/CLAUDE.md").text());
            assertEquals(latin1.length, files.get("latin1.txt").size());
            assertEquals(sha256(latin1), files.get("latin1.txt").sha256());
            assertEquals("Rules before.\n", source.read(List.of("AGENTS.md")).get("AGENTS.md").text());

            assertEquals(before, state(workspace, grant));
            assertTrue(before.contains("Rules after."), before);
        } finally {
            sandboxes.destroy(id);
        }
    }

    /** The working tree and the index. */
    private static String state(Workspace workspace, RunGrant grant) {
        return workspace
                .execute(grant, new Command(
                        List.of("sh", "-c", "git status --porcelain=v1; git ls-files -s; cat AGENTS.md"),
                        null, Duration.ofSeconds(30), 100_000))
                .stdout();
    }

    private static RunAccess access(CodeChange start) {
        return new RunAccess() {
            @Override
            public Optional<RunGrant> find(String token) {
                return Optional.empty();
            }

            @Override
            public boolean openWorkspace(RunId runId, int attempt) {
                return true;
            }

            @Override
            public Optional<CodeChange> startingChange(String token, RunId runId, int attempt) {
                return Optional.of(start);
            }
        };
    }

    private static SandboxApi sandboxes(SandboxService service) {
        return new SandboxApi() {
            private SandboxKey key(SandboxId id) {
                return new SandboxKey(id.runId(), id.attempt());
            }

            @Override
            public void create(SandboxSpec spec) {
                var start = spec.start();
                service.create(
                        key(spec.id()),
                        spec.repository(),
                        start == null ? null : new Changes(start.baseCommit(), start.patch(), start.threeWay()));
            }

            @Override
            public CommandResult run(SandboxId id, Command command) {
                var result = service.run(
                        key(id),
                        new Program(
                                command.arguments(), command.stdin(), command.timeout(), command.maxOutputBytes()));
                return new CommandResult(
                        result.exitCode(), result.stdout(), result.stderr(), result.truncated(), result.timedOut(),
                        List.of());
            }

            @Override
            public Optional<ChangeSet> changes(SandboxId id) {
                return Optional.empty();
            }

            @Override
            public List<EgressRequest> egress(SandboxId id) {
                return List.of();
            }

            @Override
            public void destroy(SandboxId id) {
                service.destroy(key(id));
            }

            @Override
            public List<String> repositories() {
                return service.repositoryNames();
            }
        };
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static String cli() {
        var configured = System.getenv("ASF_CONTAINER_CLI");
        if (configured != null) {
            return configured;
        }
        return Stream.of(System.getenv("PATH").split(java.io.File.pathSeparator))
                        .anyMatch(directory -> Files.isExecutable(Path.of(directory, "docker")))
                ? "docker"
                : "podman";
    }

    private String host(String... command) throws IOException, InterruptedException {
        var process = new ProcessBuilder(command).directory(repository.toFile()).redirectErrorStream(true).start();
        var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), output);
        return output;
    }

    /** Isolated only when a runtime for that is named, as most machines have none. */
    private static DockerRuntime.Isolation isolation() {
        var runtime = System.getenv("ASF_SANDBOX_RUNTIME");
        return runtime == null || runtime.isBlank()
                ? DockerRuntime.Isolation.sharedKernel()
                : DockerRuntime.Isolation.ownKernel(runtime);
    }
}
