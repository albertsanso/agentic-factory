package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.agentexecution.core.AgentCatalogue;
import dev.asf.agentexecution.core.InvalidAgentException;
import dev.asf.agentexecution.core.domain.model.AgentRule;
import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.ChangePolicy;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class AgentFilesTest {

    @TempDir
    Path directory;

    @Test
    void readsOneVersionPerFolder() throws IOException {
        write("coder/1.0.0", """
                model: claude
                tools:
                  - write_file
                limits:
                  calls: 3
                rules:
                  - tool: write_file
                    argument: path
                    deny: [".github/**"]
                """);
        write("coder/1.1.0", "model: claude\ntools: [read_file]\n");

        var versions = read(directory);

        assertThat(versions).extracting(AgentVersion::toString).containsExactly("coder@1.0.0", "coder@1.1.0");
        assertThat(versions.getFirst().callLimit()).isEqualTo(3);
        assertThat(versions.getFirst().rules())
                .containsExactly(new AgentRule("write_file", "path", List.of(".github/**")));
        assertThat(versions.getFirst().prompt()).isEqualTo("You code.\n");
        assertThat(versions.getLast().callLimit()).isEqualTo(500);
    }

    @Test
    void readsTheShippedRoles() throws IOException {
        var versions = read(Path.of("../config/agents"));

        assertThat(versions).extracting(AgentVersion::toString).containsExactly(
                "analyst@1.0.0", "build-analyst@1.0.0", "coder@1.0.0", "coder@1.1.0", "coder@1.2.0", "iteration-planner@1.0.0", "planner@1.0.0",
                "pull-request-reviewer@1.0.0", "pull-request-security@1.0.0", "release-writer@1.0.0", "reviewer@1.0.0", "reviewer@1.1.0", "security@1.0.0",
                "security@1.1.0", "sre@1.0.0", "test-reviewer@1.0.0", "test-writer@1.0.0", "tester@1.0.0", "tester@1.1.0",
                "tester@1.2.0", "tester@1.3.0");
        // The versions that ask for a context pack; those before them stay as they were published.
        assertThat(versions)
                .filteredOn(version -> version.contextTokens() != 0)
                .allSatisfy(version -> {
                    assertThat(version.contextTokens()).isEqualTo(8_000);
                    assertThat(version.prompt()).contains("<repository-context-");
                })
                .extracting(AgentVersion::toString)
                .containsExactly("analyst@1.0.0", "build-analyst@1.0.0", "coder@1.2.0", "planner@1.0.0", "pull-request-reviewer@1.0.0",
                        "pull-request-security@1.0.0",
                        "reviewer@1.1.0", "security@1.1.0", "sre@1.0.0", "test-reviewer@1.0.0", "test-writer@1.0.0", "tester@1.2.0",
                        "tester@1.3.0");
        assertThat(versions).allSatisfy(version -> {
            assertThat(version.model()).isEqualTo("claude-opus-5-5");
            assertThat(version.effort()).isEqualTo("high");
            assertThat(version.callLimit()).isEqualTo(500);
            assertThat(version.rules()).isEmpty();
            var ofPullRequests = version.role().startsWith("pull-request-");
            // The Analyst and the Planner do not review, but they cannot keep a change either.
            var reviews = ofPullRequests
                    || version.role().equals("analyst")
                    || version.role().equals("planner")
                    || version.role().equals("iteration-planner")
                    || version.role().equals("release-writer")
                    || version.role().equals("reviewer")
                    || version.role().equals("security")
                    || version.role().equals("test-reviewer")
                    || version.role().equals("build-analyst")
                    || version.role().equals("sre");
            assertThat(version.changes()).isEqualTo(reviews ? ChangePolicy.DISCARD : ChangePolicy.COLLECT);
            assertThat(version.produces().toString())
                    .isEqualTo(version.role().equals("analyst") ? "specification@1.0.0"
                            : version.role().equals("planner") ? "plan@1.0.0"
                            : version.role().equals("iteration-planner") ? "scope-proposal@1.0.0"
                            : version.role().equals("release-writer") ? "release-notes@1.0.0"
                            : version.role().equals("build-analyst") ? "diagnosis@1.0.0"
                            : version.role().equals("sre") ? "incident-report@1.0.0"
                            : version.toString().equals("tester@1.3.0") ? "report@4.0.0"
                            : ofPullRequests ? "report@3.0.0"
                            : reviews || version.role().equals("test-writer") ? "report@2.0.0" : "report@1.0.0");
            // It judges requirements and no repository, so it has no tools and opens no sandbox.
            assertThat(version.tools()).isEqualTo(
                    version.role().equals("iteration-planner") || version.role().equals("release-writer") ? List.of() : reviews
                    ? List.of("read_file", "run_command")
                    : List.of("read_file", "write_file", "edit_file", "run_command"));
        });
    }

    @Test
    void theAgentsOfSpecificationsKeepTheRulesOfTheOthers() throws IOException {
        var versions = read(Path.of("../config/agents"));
        var coder = prompt(versions, "coder@1.2.0");

        for (var version : List.of("analyst@1.0.0", "planner@1.0.0", "tester@1.3.0")) {
            for (var rule : List.of("A tool returns what it found", "Your first message may hold")) {
                var paragraph = coder.lines().filter(line -> line.startsWith(rule)).findFirst().orElseThrow();
                assertThat(prompt(versions, version)).as(version).contains(paragraph);
            }
        }
        // A new version of the Tester adds to the last one and takes nothing away.
        assertThat(prompt(versions, "tester@1.3.0").lines().toList())
                .containsAll(prompt(versions, "tester@1.2.0").lines().toList());
    }

    private static String prompt(List<AgentVersion> versions, String name) {
        return versions.stream()
                .filter(version -> version.toString().equals(name))
                .findFirst()
                .orElseThrow()
                .prompt();
    }

    @Test
    void readsTheExampleOfTheReadme() throws IOException {
        var readme = Files.readString(Path.of("../README.md"));
        var section = readme.substring(readme.indexOf("\n## Agents\n"));
        var start = section.indexOf("```yaml\n") + "```yaml\n".length();
        write("coder/1.0.0", section.substring(start, section.indexOf("```", start)));

        var version = read(directory).getFirst();

        assertThat(version.tools()).isNotEmpty();
        assertThat(version.rules()).isNotEmpty();
    }

    @Test
    void theHashChangesWithEitherFile() throws IOException {
        var folder = write("coder/1.0.0", "model: claude\ntools: []\n");
        var first = read(directory).getFirst().contentHash();

        Files.writeString(folder.resolve("prompt.md"), "You code well.\n");
        var second = read(directory).getFirst().contentHash();
        Files.writeString(folder.resolve("agent.yaml"), "# A comment\nmodel: claude\ntools: []\n");

        assertThat(List.of(first, second, read(directory).getFirst().contentHash())).doesNotHaveDuplicates();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "model: claude\ntools: [write_file]\nlimit: {calls: 3}",
        "model: claude\nmodel: claude\ntools: []",
        "model: [claude",
        "tools: [write_file]",
        ""
    })
    void stopsOnSettingsItCannotRead(String settings) throws IOException {
        var folder = write("coder/1.0.0", settings);

        assertThatThrownBy(() -> read(directory))
                .isInstanceOf(InvalidAgentException.class)
                .hasMessageStartingWith(folder + ": ");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "context: {tokens: 8000}                    | changes: discard",
        "changes: collect; context: {tokens: 8000}  | changes: discard",
        "changes: discard                           | context.tokens"
    })
    void stopsOnAnAgentThatPlansAndBuildsOrNeverLooksAtTheRepository(String settings, String missing)
            throws IOException {
        var folder = write("planner/1.0.0",
                "model: claude\ntools: [read_file]\nproduces: {type: plan, version: 1.0.0}\n"
                        + settings.replace("; ", "\n") + "\n");

        assertThatThrownBy(() -> read(directory))
                .isInstanceOf(InvalidAgentException.class)
                .hasMessageStartingWith(folder + ": ")
                .hasMessageContaining(missing);
    }

    @Test
    void stopsOnAVersionWithoutAPrompt() throws IOException {
        var folder = write("coder/1.0.0", "model: claude\ntools: []\n");
        Files.delete(folder.resolve("prompt.md"));

        assertThatThrownBy(() -> read(directory)).hasMessage(folder + ": There is no prompt");
    }

    @Test
    void stopsOnTheLayoutWithoutVersions() throws IOException {
        var role = Files.createDirectories(directory.resolve("coder"));
        Files.writeString(role.resolve("prompt.md"), "You code.\n");

        assertThatThrownBy(() -> read(directory)).hasMessageContaining("one folder per version");
    }

    @Test
    void readsTheNamesOfThePriceList() throws IOException {
        var list = Files.writeString(directory.resolve("prices.yaml"), "models:\n  claude-a: {input: 1}\n");

        assertThat(PricedModelsFile.read(list)).containsExactly("claude-a");
        assertThatThrownBy(() -> PricedModelsFile.read(directory.resolve("missing.yaml")))
                .hasMessageContaining("the price list is missing");
        Files.writeString(list, "claude-a: {input: 1}\n");
        assertThatThrownBy(() -> PricedModelsFile.read(list)).hasMessageContaining("no list of models");
    }

    private static List<AgentVersion> read(Path directory) throws IOException {
        var priced = new HashSet<>(PricedModelsFile.read(Path.of("../config/model-prices.yaml")));
        priced.add("claude");
        return new AgentCatalogue(AgentFiles.read(directory), priced).versions();
    }

    private Path write(String version, String settings) throws IOException {
        var folder = Files.createDirectories(directory.resolve(version));
        Files.writeString(folder.resolve("agent.yaml"), settings);
        Files.writeString(folder.resolve("prompt.md"), "You code.\n");
        return folder;
    }
}
