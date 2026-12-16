package dev.asf.toolgateway.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ToolPolicyFilesTest {

    @TempDir
    Path directory;

    @Test
    void readsTheToolsTheLimitAndTheRules() throws IOException {
        write("""
                tools:
                  - write_file
                limits:
                  calls: 3
                rules:
                  - tool: write_file
                    argument: path
                    deny: [".github/**"]
                """);

        var policy = ToolPolicyFiles.read(directory);

        assertThat(policy.allows("coder", "write_file")).isTrue();
        assertThat(policy.callLimit("coder")).isEqualTo(3);
        assertThat(policy.denial("coder", "write_file", Map.of("path", ".github/a.yml"))).isPresent();
    }

    @Test
    void givesARoleWithoutLimitOrRulesTheDefaultLimit() throws IOException {
        write("tools: [write_file]\n");

        var policy = ToolPolicyFiles.read(directory);

        assertThat(policy.callLimit("coder")).isEqualTo(500);
        assertThat(policy.denial("coder", "write_file", Map.of("path", "a"))).isEmpty();
    }

    @Test
    void readsTheShippedRoles() throws IOException {
        var policy = ToolPolicyFiles.read(Path.of("../../config/agents"));

        assertThat(policy.callLimits()).containsExactlyInAnyOrderEntriesOf(Map.of("coder", 500, "tester", 500));
        assertThat(policy.rulesByRole()).isEmpty();
    }

    @Test
    void readsTheExampleOfTheReadme() throws IOException {
        var readme = Files.readString(Path.of("../../README.md"));
        var section = readme.substring(readme.indexOf("\n## Tool calls\n"));
        var start = section.indexOf("```yaml\n") + "```yaml\n".length();
        write(section.substring(start, section.indexOf("```", start)));

        var policy = ToolPolicyFiles.read(directory);

        assertThat(policy.callLimit("coder")).isEqualTo(500);
        assertThat(policy.denial("coder", "write_file", Map.of("path", ".github/a.yml"))).isPresent();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "tools: [write_file]\nlimit: {calls: 3}",
        "tools: [write_file]\nlimits: {calls: 0}",
        "tools: [write_file]\nlimits: {calls: many}",
        "tools: [write_file]\nrules: [{tool: write_file, argument: path}]",
        "tools: [write_file]\nrules: [{tool: write_file, argument: path, deny: []}]",
        "tools: [write_file]\nrules: [{tool: write_file, argument: path, denny: [a]}]",
        "tools: [write_file]\nrules: [{tool: write_file, deny: [a]}]",
        "limits: {calls: 3}"
    })
    void stopsTheStartOnAFileItCannotRead(String content) throws IOException {
        write(content);

        assertThatThrownBy(() -> ToolPolicyFiles.read(directory))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("tools.yaml");
    }

    private void write(String content) throws IOException {
        var role = Files.createDirectories(directory.resolve("coder"));
        Files.writeString(role.resolve("tools.yaml"), content);
    }
}
