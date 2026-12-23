package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class QualityFileTest {

    private static final Path SHIPPED = Path.of("../config/quality.yaml");

    @TempDir
    Path directory;

    @Test
    void readsTheShippedRules() {
        var rules = QualityFile.read(SHIPPED);

        assertThat(rules.maxVulnerabilityDataAge()).isEqualTo(Duration.ofDays(30));
        assertThat(rules.dependencies().registries()).contains("repo.maven.apache.org");
        assertThat(rules.tests()).hasSize(1);
        assertThat(rules.isTestCode("app/src/test/resources/data.json")).isTrue();
        assertThat(rules.isTestCode("app/src/main/java/a/A.java")).isFalse();
        assertThat(rules.tests().getFirst().matches("app/src/test/java/a/ATest.java")).isTrue();
        assertThat(rules.tests().getFirst().test().matcher("@Test").find()).isTrue();
    }

    @Test
    void stopsOnAMissingFile() {
        assertThatThrownBy(() -> QualityFile.read(directory.resolve("quality.yaml")))
                .hasMessageContaining("quality.yaml")
                .hasMessageContaining("missing");
    }

    @Test
    void stopsOnAnUnknownKeyAndAnInvalidPatternAndNamesFileAndRule() throws IOException {
        var shipped = Files.readString(SHIPPED);

        assertRefused(shipped + "severity: high\n", "unknown setting 'severity'");
        assertRefused(shipped.replace("    assertion:", "    ignore: x\n    assertion:"),
                "test rule 1: unknown setting 'ignore'");
        assertRefused(shipped.replace("test: '@(", "test: '((@("), "test rule 1: 'test' is not a regular expression");
        assertRefused(shipped.replace("30d", "soon"), "max-vulnerability-data-age");
        assertRefused(shipped.replace("[\"**/src/test/**/*.java\"]", "[\"/src\"]"), "test rule 1");
    }

    @Test
    void acceptsAFileWithoutTestCodeAndRefusesAMalformedPatternOfIt() throws IOException {
        var shipped = Files.readString(SHIPPED);
        var key = "test-code: [\"**/src/test/**\"]";
        var before = Files.writeString(directory.resolve("before.yaml"), shipped.replace(key + "\n", ""));

        var rules = QualityFile.read(before);

        assertThat(rules.testCode()).isEmpty();
        assertThat(rules.isTestCode("a/src/test/java/ATest.java")).isTrue();
        assertThat(rules.isTestCode("a/src/test/resources/data.json")).isFalse();
        assertRefused(shipped.replace(key, "test-code: [\"/src\"]"), "'test-code'");
        assertRefused(shipped.replace(key, "test-code: src"), "'test-code' must be a list");
    }

    private void assertRefused(String content, String message) throws IOException {
        var file = Files.writeString(directory.resolve("quality.yaml"), content);

        assertThatThrownBy(() -> QualityFile.read(file))
                .hasMessageContaining(file.toString())
                .hasMessageContaining(message);
    }
}
