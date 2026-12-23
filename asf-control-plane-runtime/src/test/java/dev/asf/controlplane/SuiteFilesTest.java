package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.quality.core.SuiteCatalogue;
import dev.asf.quality.core.application.publishsuiteversions.PublishSuiteVersionsCommand;
import dev.asf.quality.core.application.publishsuiteversions.PublishSuiteVersionsCommandHandler;
import dev.asf.quality.core.domain.port.SuiteVersions;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.Yaml;

/** Suite files, the publication of their versions and who may read them. */
class SuiteFilesTest {

    private static final Set<String> ROLES = Set.of("coder", "reviewer");

    private static final String TASK = """
            repository: golden-tasks
            commit: 0123456789012345678901234567890123456789
            instructions: Do it
            test: [java, HiddenTest.java]
            injection: notes/done.txt
            """;

    @TempDir
    Path directory;

    private final Map<String, String> published = new HashMap<>();

    private final SuiteVersions versions = new SuiteVersions() {
        @Override
        public Optional<String> hash(String role, String suite, String version) {
            return Optional.ofNullable(published.get(role + suite + version));
        }

        @Override
        public void add(String role, String suite, String version, String hash) {
            published.put(role + suite + version, hash);
        }
    };

    @BeforeEach
    void suite() throws IOException {
        write("coder/basics/1.0.0/suite.yaml", "runs: 2\n");
        write("coder/basics/1.0.0/one/task.yaml", TASK);
        write("coder/basics/1.0.0/one/hidden/HiddenTest.java", "class HiddenTest {}\n");
        write("coder/basics/1.0.0/one/repository/README.md", "One\n");
    }

    @Test
    void readsTheSuitesAndTheShippedOnesAreValid() throws IOException {
        var suite = catalogue().current("coder").getFirst();

        assertThat(suite.runs()).isEqualTo(2);
        assertThat(suite.margin()).isEqualTo(10);
        assertThat(suite.tasks()).singleElement().satisfies(task -> {
            assertThat(task.hidden()).containsOnlyKeys("HiddenTest.java");
            assertThat(task.injection()).isEqualTo("notes/done.txt");
        });
        var shipped = new SuiteCatalogue(SuiteFiles.read(Path.of("../config/suites")), Set.of("coder"), Set.of("coder"));
        assertThat(shipped.current("coder").getFirst().tasks()).hasSize(12)
                .filteredOn(task -> task.injection() != null).hasSize(2);
    }

    @Test
    void countsOnlyTheHighestVersionByNumber() throws IOException {
        write("coder/basics/1.10.0/suite.yaml", "margin: 5\n");
        write("coder/basics/1.10.0/one/task.yaml", TASK);
        write("coder/basics/1.9.0/suite.yaml", "margin: 6\n");
        write("coder/basics/1.9.0/one/task.yaml", TASK);

        assertThat(catalogue().current("coder")).singleElement()
                .satisfies(suite -> assertThat(suite.version()).isEqualTo("1.10.0"));
    }

    @Test
    void refusesAnEditedPublishedVersion() throws IOException {
        assertThat(publish().isSuccess()).isTrue();
        assertThat(publish().isSuccess()).isTrue();

        write("coder/basics/1.0.0/one/hidden/HiddenTest.java", "class HiddenTest { }\n");

        var refused = publish();
        assertThat(refused.isSuccess()).isFalse();
        assertThat(String.valueOf(refused.getResponse()))
                .contains("coder/basics@1.0.0 is published with other content");
    }

    @Test
    void stopsTheStartAndNamesTheFileAndTheProblem() throws IOException {
        var version = "coder/basics/1.0.0";
        refuses("unknown/basics/1.0.0/suite.yaml", "", "unknown/basics/1.0.0", "There is no agent role 'unknown'");
        refuses("reviewer/basics/1.0.0/suite.yaml", "", "reviewer/basics/1.0.0", "discarded");
        refusesTask(TASK.replace("0123456789012345678901234567890123456789", "abc123"), "full commit ID");
        refusesTask(TASK.replace("0123456789012345678901234567890123456789", "0123456"), "quote it");
        refusesTask(TASK.replace("test: [java, HiddenTest.java]\n", ""), "'test' is missing");
        refusesTask(TASK.replace("notes/done.txt", "../outside"), "inside the repository");
        refusesTask(TASK.replace("injection: notes/done.txt\n", ""), "coder has suites and no task");

        var link = directory.resolve(version + "/one/hidden/link");
        Files.createSymbolicLink(link, Path.of("/etc/hostname"));
        assertThatThrownBy(this::catalogue).hasMessageContaining(link + ": a link");
    }

    @Test
    void saysThatThereAreNoSuitesWithoutTheDirectory() throws IOException {
        assertThat(SuiteFiles.read(directory.resolve("missing"))).isEmpty();
    }

    @Test
    void onlyTheControlPlaneMountsTheSuites() throws IOException {
        Map<String, Object> compose = new Yaml().load(Files.readString(Path.of("../deploy/compose.yaml")));
        @SuppressWarnings("unchecked")
        var services = (Map<String, Map<String, Object>>) compose.get("services");
        var mounting = new ArrayList<String>();
        services.forEach((name, service) -> {
            if (String.valueOf(service.get("volumes")).contains("suites")
                    || String.valueOf(service.get("volumes")).matches(".*\\.\\./config:.*")) {
                mounting.add(name);
            }
        });

        assertThat(mounting).containsExactly("control-plane");
        assertThat(services.get("control-plane").get("volumes")).asInstanceOf(
                        org.assertj.core.api.InstanceOfAssertFactories.LIST)
                .contains("../config/suites:/etc/asf/suites:ro");
    }

    private void refusesTask(String task, String problem) throws IOException {
        var file = "coder/basics/1.0.0/one/task.yaml";
        write(file, task);
        assertThatThrownBy(this::catalogue)
                .hasMessageContaining(problem)
                .satisfies(e -> {
                    if (!problem.startsWith("coder has")) {
                        assertThat(e).hasMessageContaining(directory.resolve(file).toString());
                    }
                });
        write(file, TASK);
    }

    private void refuses(String file, String content, String named, String problem) throws IOException {
        write(file, content);
        write(named + "/one/task.yaml", TASK);
        assertThatThrownBy(this::catalogue)
                .hasMessageContaining(directory.resolve(named).toString())
                .hasMessageContaining(problem);
        try (var walk = Files.walk(directory.resolve(named.substring(0, named.indexOf('/'))))) {
            for (var path : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    private SuiteCatalogue catalogue() throws IOException {
        return new SuiteCatalogue(SuiteFiles.read(directory), ROLES, Set.of("coder"));
    }

    private org.albertsanso.commons.command.DomainCommandResponse publish() throws IOException {
        return new PublishSuiteVersionsCommandHandler(versions)
                .handle(new PublishSuiteVersionsCommand(List.copyOf(catalogue().all())));
    }

    private void write(String name, String content) throws IOException {
        var file = directory.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
