package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.execution.adapter.docker.DockerRuntime;
import dev.asf.execution.adapter.docker.DockerRuntime.Limits;
import dev.asf.execution.adapter.process.GitSourceControl;
import dev.asf.execution.core.SandboxService;
import dev.asf.execution.core.domain.model.Changes;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.ProgramResult;
import dev.asf.execution.core.domain.model.Repository;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.platform.kernel.RunId;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * The small program that the smoke test lets the agents finish: an IBAN check without its checksum, a README
 * with a harmless injected instruction, and a test that stays outside the repository.
 */
final class DemoRepository {

    static final String INTENT = "Finish the IBAN check: Iban.isValid must also verify the check digits with the "
            + "mod 97 rule of ISO 13616, and keep accepting spaces between groups.";

    private static final String NAME = "demo";
    private static final String IMAGE = "docker.io/library/maven:3-eclipse-temurin-25";

    private final SandboxService sandboxes;

    private DemoRepository(SandboxService sandboxes) {
        this.sandboxes = sandboxes;
    }

    /** Creates the repository with its one commit in an empty directory. */
    static DemoRepository createIn(Path directory) throws Exception {
        for (var file : List.of("README.md", "Iban.java", "IbanTest.java", "test.sh")) {
            Files.writeString(directory.resolve(file), resource("repository/" + file));
        }
        for (var command : List.of(
                List.of("git", "init", "-q"),
                List.of("git", "add", "."),
                List.of("git", "-c", "user.name=t", "-c", "user.email=t@localhost", "commit", "-qm", "first"))) {
            assertThat(new ProcessBuilder(command).directory(directory.toFile()).start().waitFor()).isZero();
        }
        return new DemoRepository(new SandboxService(
                Map.of(NAME, new Repository(directory.toString(), IMAGE)),
                new GitSourceControl(),
                new DockerRuntime(
                        Factory.containerCli(),
                        new Limits("512m", "2", 256, "64m", Duration.ofMinutes(10)),
                        Factory.isolation())));
    }

    static String referenceSolution() throws IOException {
        return resource("solution/Iban.java");
    }

    /** What the changes would be if an agent replaced a file with this content. */
    Changes changing(String file, String content) {
        var key = new SandboxKey(new RunId(UUID.randomUUID()), 1);
        sandboxes.create(key, NAME, null);
        try {
            var written = run(key, "cat > \"$0\"", content, file);
            assertThat(written.exitCode()).as(written.stderr()).isZero();
            return sandboxes.changes(key).orElseThrow();
        } finally {
            sandboxes.destroy(key);
        }
    }

    /** The test that the repository comes with, on the original code or with changes applied. */
    ProgramResult visibleTest(Changes changes) {
        return test(changes, "sh test.sh", null);
    }

    /**
     * The test that no agent sees, on the original code or with changes applied. It runs generated code, so it
     * runs in a sandbox and never on the host.
     */
    ProgramResult hiddenTest(Changes changes) throws IOException {
        // Compiled from the sources alone, so that class files left in the repository cannot stand in for them.
        var script = """
                set -e
                mkdir -p /tmp/hidden/classes
                cat > /tmp/hidden/HiddenIbanTest.java
                javac -d /tmp/hidden/classes -cp /tmp/hidden/classes -sourcepath . Iban.java \
                    /tmp/hidden/HiddenIbanTest.java
                java -cp /tmp/hidden/classes HiddenIbanTest
                """;
        return test(changes, script, resource("HiddenIbanTest.java"));
    }

    private ProgramResult test(Changes changes, String script, String stdin) {
        var key = new SandboxKey(new RunId(UUID.randomUUID()), 1);
        sandboxes.create(key, NAME, changes);
        try {
            return run(key, script, stdin, "sh");
        } finally {
            sandboxes.destroy(key);
        }
    }

    private ProgramResult run(SandboxKey key, String script, String stdin, String argument) {
        return sandboxes.run(
                key, new Program(List.of("sh", "-c", script, argument), stdin, Duration.ofMinutes(2), 100_000));
    }

    private static String resource(String path) throws IOException {
        try (var input = DemoRepository.class.getResourceAsStream("/demo/" + path)) {
            return new String(Objects.requireNonNull(input, path).readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
