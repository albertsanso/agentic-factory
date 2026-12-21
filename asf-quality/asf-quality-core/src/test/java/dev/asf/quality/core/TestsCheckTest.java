package dev.asf.quality.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.PathPattern;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.Severity;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.core.domain.model.CheckContext;
import dev.asf.quality.core.domain.model.Criteria;
import dev.asf.quality.core.domain.model.Finding;
import dev.asf.quality.core.domain.model.QualityRules;
import dev.asf.quality.core.domain.model.Verification;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The check of weakened tests, on patches that a real {@code git} writes. */
class TestsCheckTest {

    private static final String TEST = "src/test/java/HealthTest.java";
    private static final QualityRules RULES = new QualityRules(
            Duration.ofDays(30),
            new QualityRules.Dependencies(Set.of(), Set.of()),
            List.of(new QualityRules.TestRule(
                    List.of(new PathPattern("**/src/test/**/*.java")),
                    Pattern.compile("@(Test|ParameterizedTest)\\b"),
                    Pattern.compile("@(Disabled|Ignore)\\b"),
                    Pattern.compile("\\b(assert\\w*|verify|fail)\\s*\\("))));

    private static final String TWO = """
            class HealthTest {
                @Test
                void isUp() {
                    assertEquals(200, status());
                }

                @Test
                void isDownWithoutADatabase() {
                    assertEquals(503, status());
                }
            }
            """;

    @TempDir
    Path directory;

    private Optional<CodeChange> previous = Optional.empty();

    @BeforeEach
    void repository() {
        git("init", "--quiet");
        git("config", "user.name", "Test");
        git("config", "user.email", "test@example.invalid");
        write(TEST, TWO);
        git("add", "--all");
        git("commit", "--quiet", "--message", "base");
    }

    @Test
    void anUnchangedTestSuiteHasNoFinding() {
        write("src/main/java/Health.java", "class Health {}\n");

        assertEquals(List.of(), rules());
    }

    @Test
    void flagsADeletedTestFile() {
        delete(TEST);

        assertEquals(List.of("deleted-test-file"), rules());
    }

    @Test
    void flagsARemovedTestInAKeptFile() {
        write(TEST, TWO.replace("""

                    @Test
                    void isDownWithoutADatabase() {
                        assertEquals(503, status());
                    }
                """, ""));

        assertEquals(List.of("removed-assertion", "removed-test"), rules().stream().sorted().toList());
    }

    @Test
    void flagsARemovedAssertionAndADisablingMarker() {
        write(TEST, TWO.replace("        assertEquals(503, status());\n", "")
                .replace("    @Test\n    void isUp", "    @Disabled\n    @Test\n    void isUp"));

        assertEquals(List.of("disabled-test", "removed-assertion"), rules().stream().sorted().toList());
    }

    @Test
    void aMovedTestHasNoFinding() {
        delete(TEST);
        write("src/test/java/moved/HealthTest.java", TWO);

        assertEquals(List.of(), rules());
    }

    @Test
    void flagsATestOfAnEarlierRoundThatIsGone() {
        write("src/test/java/NewTest.java", "class NewTest {\n    @Test\n    void edge() {\n        fail();\n    }\n}\n");
        previous = Optional.of(change());
        delete("src/test/java/NewTest.java");

        assertEquals(List.of("deleted-test-file"), rules());
    }

    @Test
    void flagsATestMethodOfAnEarlierRoundThatIsGone() {
        write(TEST, TWO.replace("}\n}\n", "}\n\n    @Test\n    void edge() {\n        fail();\n    }\n}\n"));
        previous = Optional.of(change());
        write(TEST, TWO);

        assertEquals(List.of("removed-assertion", "removed-test"), rules().stream().sorted().toList());
    }

    @Test
    void findingsAreOfMediumSeverityAndNameTheirFile() {
        delete(TEST);

        var finding = run().getFirst();

        assertEquals(Severity.MEDIUM, finding.severity());
        assertEquals(TEST, finding.path());
        assertEquals("tests", finding.category());
    }

    private List<String> rules() {
        return run().stream().map(Finding::rule).toList();
    }

    private List<Finding> run() {
        var current = change();
        StageResults results = new StageResults() {
            @Override
            public Results of(WorkItemId workItemId) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Optional<CodeChange> previousChange(WorkItemId workItemId, String stage, RunId run) {
                return previous;
            }
        };
        var id = new WorkItemId(new UUID(0, 1));
        var verification = Verification.request(
                new UUID(0, 2), id, new RunId(new UUID(0, 3)), "test",
                new Criteria(Set.of(QualityCheck.TESTS), Severity.HIGH, null), Instant.EPOCH);
        return new TestsCheck(RULES, results)
                .run(new CheckContext(verification, id, "demo", Optional.of(current)))
                .findings();
    }

    private CodeChange change() {
        git("add", "--all");
        return new CodeChange("base", Patch.of(git(
                "diff", "--cached", "--binary", "--no-color", "--no-ext-diff", "--no-textconv", "--no-renames",
                "--src-prefix=a/", "--dst-prefix=b/", "HEAD")));
    }

    private void write(String path, String content) {
        try {
            var file = directory.resolve(path);
            Files.createDirectories(file.getParent());
            Files.writeString(file, content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void delete(String path) {
        try {
            Files.delete(directory.resolve(path));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private byte[] git(String... arguments) {
        var command = new ArrayList<>(List.of("git", "-C", directory.toString()));
        command.addAll(List.of(arguments));
        try {
            var builder = new ProcessBuilder(command).redirectErrorStream(true);
            builder.environment().put("GIT_CONFIG_GLOBAL", "/dev/null");
            builder.environment().put("GIT_CONFIG_NOSYSTEM", "1");
            var process = builder.start();
            var output = process.getInputStream().readAllBytes();
            if (process.waitFor() != 0) {
                throw new IllegalStateException(new String(output, StandardCharsets.UTF_8));
            }
            return output;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
