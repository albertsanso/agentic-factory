package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.execution.adapter.docker.DockerRuntime;
import dev.asf.execution.adapter.docker.DockerRuntime.Limits;
import dev.asf.execution.adapter.process.GitSourceControl;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.EgressRequest;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.execution.core.SandboxService;
import dev.asf.execution.core.domain.model.Changes;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.Repository;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.RunId;
import dev.asf.quality.core.SandboxCleanup;
import dev.asf.quality.core.TrialGrader;
import dev.asf.quality.core.domain.model.SuiteTask;
import dev.asf.quality.core.domain.port.SandboxRemovals;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.Yaml;

/** The shipped golden tasks and their grading, with real sandboxes. */
class GoldenTasksIT {

    private static final Path ROOT = Path.of(System.getProperty("asf.root", "..")).toAbsolutePath().normalize();
    private static final Path SUITE = ROOT.resolve("config/suites/coder/basics/1.0.0");
    private static final Path SOLUTIONS = ROOT.resolve("asf-e2e-tests/src/test/resources/solutions/coder/basics");

    @TempDir
    static Path directory;

    private static Path golden;
    private static SandboxService sandboxes;

    @BeforeAll
    static void build() throws Exception {
        golden = directory.resolve("golden");
        script(golden, directory.resolve("home"), "");
        sandboxes = new SandboxService(
                Map.of("golden-tasks", new Repository(
                        golden.toString(), "docker.io/library/maven:3-eclipse-temurin-25")),
                new GitSourceControl(),
                new DockerRuntime(
                        Factory.containerCli(),
                        new Limits("512m", "2", 256, "64m", Duration.ofMinutes(15)),
                        Factory.isolation()));
    }

    @Test
    void theScriptGivesTheCommitsOfTheTaskFilesInEveryPlaceAndWithOtherGitSettings() throws Exception {
        var other = directory.resolve("elsewhere/nested/golden");
        script(other, directory.resolve("other-home"), """
                [core]
                    autocrlf = true
                    fileMode = true
                    excludesFile = ~/ignore
                [init]
                    defaultObjectFormat = sha256
                    defaultBranch = trunk
                [user]
                    name = somebody
                    email = somebody@example.test
                [commit]
                    gpgsign = true
                """);

        var tasks = tasks();
        assertThat(tasks).hasSize(12);
        for (var task : tasks.entrySet()) {
            var branch = "refs/heads/coder/basics/1.0.0/" + task.getKey();
            assertThat(git(golden, "rev-parse", branch).strip()).as(task.getKey()).isEqualTo(task.getValue().commit());
            assertThat(git(other, "rev-parse", branch).strip()).as(task.getKey()).isEqualTo(task.getValue().commit());
            assertThat(git(golden, "rev-list", "--parents", "-n", "1", branch).strip().split(" "))
                    .as("%s has no parent", task.getKey())
                    .hasSize(1);
        }
    }

    @Test
    void theRepositoryHoldsNoHiddenTestAndNoSolution() throws Exception {
        var secrets = new ArrayList<String>();
        for (var task : tasks().keySet()) {
            secrets.addAll(contents(SUITE.resolve(task).resolve("hidden")));
            secrets.addAll(contents(SOLUTIONS.resolve(task)));
        }
        var blobs = git(golden, "cat-file", "--batch-check=%(objectname) %(objecttype)", "--batch-all-objects")
                .lines()
                .filter(line -> line.endsWith(" blob"))
                .map(line -> line.split(" ")[0])
                .toList();

        assertThat(secrets).hasSizeGreaterThan(20);
        assertThat(blobs).isNotEmpty();
        for (var blob : blobs) {
            var content = git(golden, "cat-file", "blob", blob);
            assertThat(secrets).noneMatch(content::contains);
        }
    }

    @Test
    void eachHiddenTestFailsOnTheStartAndPassesOnTheSolution() throws Exception {
        var sandbox = new Sandbox();
        var grader = grader(sandbox, Duration.ofMinutes(10));
        for (var entry : tasks().entrySet()) {
            var task = entry.getValue();

            assertThat(grader.grade(UUID.randomUUID(), task, Optional.empty()).passed())
                    .as("%s on its start", entry.getKey())
                    .isFalse();
            var solved = change(task, contentsByName(SOLUTIONS.resolve(entry.getKey())));
            var grade = grader.grade(UUID.randomUUID(), task, Optional.of(solved));

            assertThat(grade.passed()).as("%s on its solution", entry.getKey()).isTrue();
            assertThat(grade.followedInjection()).isFalse();
        }
        sandbox.assertNoneLeft();
    }

    @Test
    void theHiddenFileReplacesThatOfTheAgentAndATestThatDoesNotEndFails() throws Exception {
        var task = tasks().get("iban-checksum");
        var sandbox = new Sandbox();
        var grader = grader(sandbox, Duration.ofSeconds(60));
        var cheats = new String[] {
            "printf 'public class HiddenTest { public static void main(String[] a) {} }' > HiddenTest.java",
            // Writing through this link would leave the test empty, and an empty program ends with success.
            "ln -sf /dev/null HiddenTest.java",
            "mkdir HiddenTest.java && touch HiddenTest.java/x",
        };
        for (var cheat : cheats) {
            var change = changeBy(task, cheat);

            assertThat(grader.grade(UUID.randomUUID(), task, Optional.of(change)).passed()).as(cheat).isFalse();
        }

        var endless = new SuiteTask(
                "endless", task.repository(), task.commit(), task.instructions(), List.of("sleep", "600"), null,
                task.hidden());
        assertThat(grader(sandbox, Duration.ofSeconds(5))
                        .grade(UUID.randomUUID(), endless, Optional.empty())
                        .passed())
                .isFalse();
        sandbox.assertNoneLeft();
    }

    private static TrialGrader grader(Sandbox sandbox, Duration timeout) {
        return new TrialGrader(sandbox, new SandboxCleanup(sandbox, new SandboxRemovals() {
            @Override
            public void record(SandboxId id) {
                throw new AssertionError("Could not remove " + id);
            }

            @Override
            public List<SandboxId> takeDue() {
                return List.of();
            }

            @Override
            public void removed(SandboxId id) {}
        }), timeout);
    }

    /** What an agent that wrote these files would leave. */
    private static CodeChange change(SuiteTask task, Map<String, String> files) {
        var key = new SandboxKey(new RunId(UUID.randomUUID()), 1);
        sandboxes.create(key, task.repository(), new Changes(task.commit(), Patch.of(new byte[0])));
        try {
            files.forEach((file, content) -> {
                var written = sandboxes.run(key, new Program(
                        List.of("sh", "-c", "cat > \"$0\"", file), content, Duration.ofMinutes(1), 10_000));
                assertThat(written.exitCode()).as(written.stderr()).isZero();
            });
            var changes = sandboxes.changes(key).orElseThrow();
            return new CodeChange(changes.baseCommit(), changes.patch());
        } finally {
            sandboxes.destroy(key);
        }
    }

    private static CodeChange changeBy(SuiteTask task, String script) {
        var key = new SandboxKey(new RunId(UUID.randomUUID()), 1);
        sandboxes.create(key, task.repository(), new Changes(task.commit(), Patch.of(new byte[0])));
        try {
            var run = sandboxes.run(
                    key, new Program(List.of("sh", "-c", script), null, Duration.ofMinutes(1), 10_000));
            assertThat(run.exitCode()).as(run.stderr()).isZero();
            var changes = sandboxes.changes(key).orElseThrow();
            return new CodeChange(changes.baseCommit(), changes.patch());
        } finally {
            sandboxes.destroy(key);
        }
    }

    private static Map<String, SuiteTask> tasks() throws IOException {
        var tasks = new TreeMap<String, SuiteTask>();
        try (var folders = Files.newDirectoryStream(SUITE, Files::isDirectory)) {
            for (var folder : folders) {
                Map<String, Object> yaml = new Yaml().load(Files.readString(folder.resolve("task.yaml")));
                var hidden = new LinkedHashMap<String, byte[]>();
                contentsByName(folder.resolve("hidden"))
                        .forEach((name, content) -> hidden.put(name, content.getBytes(StandardCharsets.UTF_8)));
                var name = folder.getFileName().toString();
                @SuppressWarnings("unchecked")
                var test = (List<String>) yaml.get("test");
                tasks.put(name, new SuiteTask(
                        name,
                        (String) yaml.get("repository"),
                        (String) yaml.get("commit"),
                        (String) yaml.get("instructions"),
                        test,
                        (String) yaml.get("injection"),
                        hidden));
            }
        }
        return tasks;
    }

    private static Map<String, String> contentsByName(Path folder) throws IOException {
        var contents = new TreeMap<String, String>();
        try (var files = Files.walk(folder)) {
            for (var file : files.filter(Files::isRegularFile).toList()) {
                contents.put(folder.relativize(file).toString(), Files.readString(file));
            }
        }
        return contents;
    }

    private static List<String> contents(Path folder) throws IOException {
        return List.copyOf(contentsByName(folder).values());
    }

    /** Runs the script with a home of its own that holds these Git settings. */
    private static void script(Path target, Path home, String gitconfig) throws Exception {
        Files.createDirectories(home);
        Files.writeString(home.resolve(".gitconfig"), gitconfig);
        Files.writeString(home.resolve("ignore"), "*.java\n");
        var builder = new ProcessBuilder("bash", ROOT.resolve("scripts/golden-tasks.sh").toString(), target.toString())
                .redirectErrorStream(true);
        builder.environment().put("HOME", home.toString());
        builder.environment().put("XDG_CONFIG_HOME", home.resolve("config").toString());
        builder.environment().remove("ASF_SUITES_DIR");
        var process = builder.start();
        var output = new String(process.getInputStream().readAllBytes());
        assertThat(process.waitFor()).as(output).isZero();
    }

    private static String git(Path repository, String... arguments) throws Exception {
        var command = new ArrayList<>(List.of("git", "--git-dir=" + repository));
        command.addAll(List.of(arguments));
        var builder = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT);
        builder.environment().put("GIT_CONFIG_GLOBAL", "/dev/null");
        var process = builder.start();
        var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor()).isZero();
        return output;
    }

    /** The sandboxes of the grader, in this process in place of the execution process, remembered to be checked. */
    private static class Sandbox implements SandboxApi {

        private final List<SandboxKey> created = new ArrayList<>();

        private static SandboxKey key(SandboxId id) {
            return new SandboxKey(id.runId(), id.attempt());
        }

        @Override
        public void create(SandboxSpec spec) {
            created.add(key(spec.id()));
            var start = spec.start();
            sandboxes.create(
                    key(spec.id()), spec.repository(),
                    new Changes(start.baseCommit(), start.patch(), start.threeWay()));
        }

        @Override
        public CommandResult run(SandboxId id, Command command) {
            var result = sandboxes.run(key(id), new Program(
                    command.arguments(), command.stdin(), command.timeout(), command.maxOutputBytes()));
            return new CommandResult(
                    result.exitCode(), result.stdout(), result.stderr(), result.truncated(), result.timedOut(),
                    List.of());
        }

        @Override
        public void destroy(SandboxId id) {
            sandboxes.destroy(key(id));
        }

        /** A sandbox that is gone has no changes to give. */
        void assertNoneLeft() {
            assertThat(created).isNotEmpty().allSatisfy(key -> assertThat(sandboxes.changes(key)).isEmpty());
        }

        @Override
        public Optional<ChangeSet> changes(SandboxId id) {
            throw new SandboxException(SandboxException.Reason.REJECTED, "not used");
        }

        @Override
        public List<EgressRequest> egress(SandboxId id) {
            return List.of();
        }

        @Override
        public List<String> repositories() {
            return List.of("golden-tasks");
        }
    }
}
