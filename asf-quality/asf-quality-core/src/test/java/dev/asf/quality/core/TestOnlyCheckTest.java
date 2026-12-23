package dev.asf.quality.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import dev.asf.quality.core.domain.model.Criterion;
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

/** The check that only test code changed, on patches that a real {@code git} writes. */
class TestOnlyCheckTest {

    private static final QualityRules RULES = new QualityRules(
            Duration.ofDays(30),
            new QualityRules.Dependencies(Set.of(), Set.of()),
            List.of(new QualityRules.TestRule(
                    List.of(new PathPattern("**/src/test/**/*.java")),
                    Pattern.compile("@Test\\b"),
                    Pattern.compile("@Disabled\\b"),
                    Pattern.compile("\\bassert\\w*\\s*\\("))),
            List.of(new PathPattern("**/src/test/**")));

    private static final String PRODUCT = "src/main/java/Health.java";

    @TempDir
    Path directory;

    private Optional<CodeChange> imported = Optional.empty();

    @BeforeEach
    void repository() {
        git("init", "--quiet");
        git("config", "user.name", "Test");
        git("config", "user.email", "test@example.invalid");
        write(PRODUCT, "class Health {\n    int status() {\n        return 200;\n    }\n}\n");
        write("pom.xml", "<project/>\n");
        write("logo.bin", "\0one");
        git("add", "--all");
        git("commit", "--quiet", "--message", "base");
    }

    @Test
    void testsTestDataAndAnEmptyChangeMeetIt() {
        assertTrue(run().met());

        write("src/test/java/HealthTest.java", "class HealthTest {}\n");
        write("src/test/resources/data.json", "{}\n");

        assertTrue(run().met(), run().measured());
    }

    @Test
    void namesEditedAddedDeletedBinaryAndBuildFiles() {
        write(PRODUCT, "class Health {}\n");
        write("src/main/java/Other.java", "class Other {}\n");
        delete("logo.bin");
        write("image.bin", "\0two");
        write("pom.xml", "<project></project>\n");

        var criterion = run();

        assertEquals(QualityCheck.TEST_ONLY.label(), criterion.name());
        assertTrue(!criterion.met());
        for (var path : List.of(PRODUCT, "src/main/java/Other.java", "logo.bin", "image.bin", "pom.xml")) {
            assertTrue(criterion.measured().contains(path), criterion.measured());
        }
    }

    @Test
    void aFileMovedOutOfTheProductCodeDoesNotMeetIt() throws IOException {
        Files.createDirectories(directory.resolve("src/test/java"));
        git("mv", PRODUCT, "src/test/java/Health.java");

        var criterion = run();

        assertTrue(!criterion.met());
        assertEquals(PRODUCT, criterion.measured());
    }

    @Test
    void linksAndSubmodulesAreNotTestCodeWhereverTheyAre() throws IOException {
        Files.createDirectories(directory.resolve("src/test/java"));
        Files.createSymbolicLink(directory.resolve("src/test/java/LinkTest.java"), Path.of("../../../pom.xml"));
        git("update-index", "--add", "--cacheinfo",
                "160000,0123456789012345678901234567890123456789,src/test/module");

        var measured = run().measured();

        assertTrue(measured.contains("src/test/java/LinkTest.java"), measured);
        assertTrue(measured.contains("src/test/module"), measured);
    }

    @Test
    void whatAPersonCommittedIsIgnoredUntilItIsEditedFurther() {
        write(PRODUCT, "class Health {}\n");
        write("logo.bin", "\0two");
        imported = Optional.of(change());

        assertTrue(run().met(), run().measured());

        write("src/test/java/HealthTest.java", "class HealthTest {}\n");
        assertTrue(run().met(), run().measured());

        write(PRODUCT, "class Health { int more; }\n");
        assertEquals(PRODUCT, run().measured());

        write(PRODUCT, "class Health {}\n");
        write("logo.bin", "\0three");
        assertEquals("logo.bin", run().measured(), "a binary file has no lines to compare");
    }

    private Criterion run() {
        var current = change();
        StageResults results = new StageResults() {
            @Override
            public Results of(WorkItemId workItemId) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Optional<CodeChange> importedChange(WorkItemId workItemId) {
                return imported;
            }
        };
        var id = new WorkItemId(new UUID(0, 1));
        var verification = Verification.request(
                new UUID(0, 2), id, new RunId(new UUID(0, 3)), "check",
                new Criteria(Set.of(QualityCheck.TEST_ONLY), Severity.HIGH, null), Instant.EPOCH);
        var result = new TestOnlyCheck(RULES, results)
                .run(new CheckContext(verification, id, "demo", Optional.of(current)));
        assertTrue(result.findings().isEmpty());
        return result.criteria().getFirst();
    }

    /** What is staged and what is in the working tree, except the submodule, which has no folder. */
    private CodeChange change() {
        git("add", "--all", "--", ".", ":(exclude)src/test/module");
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
