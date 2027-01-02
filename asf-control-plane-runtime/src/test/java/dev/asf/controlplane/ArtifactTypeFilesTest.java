package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.knowledge.core.ArtifactSchemas;
import dev.asf.knowledge.core.DeclaredArtifactType;
import dev.asf.knowledge.core.InvalidArtifactTypeException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ArtifactTypeFilesTest {

    @TempDir
    Path directory;

    @Test
    void readsTheShippedTypes() throws IOException {
        var types = ArtifactTypeFiles.read(Path.of("../config/artifact-types"));

        assertThat(types).extracting(type -> type.type() + "@" + type.version())
                .containsExactly("change-set@1.0.0", "change-set@2.0.0", "check-report@1.0.0", "diagnosis@1.0.0", "incident-report@1.0.0", "legacy-report@1.0.0", "plan@1.0.0",
                        "release-notes@1.0.0", "report@1.0.0", "report@2.0.0", "report@3.0.0",
                        "report@4.0.0", "scope-proposal@1.0.0", "specification@1.0.0", "task-change-set@1.0.0");
        types.forEach(type -> ArtifactSchemas.requireValid(type.schema()));
    }

    @Test
    void theShippedReportTypeAcceptsWhatTheReadmeSaysAReportIs() throws IOException {
        var report = ArtifactTypeFiles.read(Path.of("../config/artifact-types")).stream()
                .filter(type -> type.type().equals("report"))
                .findFirst()
                .orElseThrow();

        assertThat(ArtifactSchemas.errors(report.schema(), bytes("{\"output\":\"# Done\",\"defectsFound\":false}")))
                .isEmpty();
        assertThat(ArtifactSchemas.errors(report.schema(), bytes("{\"output\":\"# Done\"}"))).isNotEmpty();
        assertThat(ArtifactSchemas.errors(report.schema(), bytes("{\"output\":1,\"defectsFound\":false}")))
                .isNotEmpty();
    }

    @Test
    void readsTheExampleOfTheReadme() throws IOException {
        var readme = Files.readString(Path.of("../README.md"));
        var section = readme.substring(readme.indexOf("\n## Artifacts\n"));
        var start = section.indexOf("```json\n") + "```json\n".length();
        var example = section.substring(start, section.indexOf("```", start));
        write("findings/1.0.0.json", example);

        var types = ArtifactTypeFiles.read(directory);

        assertThat(types).hasSize(1);
        assertThat(types.getFirst().type()).isEqualTo("findings");
        ArtifactSchemas.requireValid(types.getFirst().schema());
        assertThat(ArtifactSchemas.errors(
                        types.getFirst().schema(),
                        bytes("{\"output\":\"x\",\"defectsFound\":true,\"findings\":[\"a\"]}")))
                .isEmpty();
        assertThat(ArtifactSchemas.errors(
                        types.getFirst().schema(), bytes("{\"output\":\"x\",\"defectsFound\":true,\"findings\":[1]}")))
                .isNotEmpty();
    }

    @Test
    void namesTypeAndVersionByTheirFolderAndFile() throws IOException {
        write("b/2.0.0.json", "{}");
        write("a/1.10.0.json", "{}");
        write("a/1.9.0.json", "{}");

        assertThat(ArtifactTypeFiles.read(directory))
                .extracting(DeclaredArtifactType::type, DeclaredArtifactType::version)
                .containsExactly(
                        org.assertj.core.api.Assertions.tuple("a", "1.10.0"),
                        org.assertj.core.api.Assertions.tuple("a", "1.9.0"),
                        org.assertj.core.api.Assertions.tuple("b", "2.0.0"));
    }

    @Test
    void refusesFilesThatAreNoVersionOfATypeAndAMissingFolder() throws IOException {
        write("report.json", "{}");
        assertThatThrownBy(() -> ArtifactTypeFiles.read(directory))
                .isInstanceOf(InvalidArtifactTypeException.class)
                .hasMessageContaining("report.json: a type holds one file per version");
        Files.delete(directory.resolve("report.json"));
        write("report/1.0.0.txt", "{}");
        assertThatThrownBy(() -> ArtifactTypeFiles.read(directory))
                .isInstanceOf(InvalidArtifactTypeException.class)
                .hasMessageContaining("1.0.0.txt: a version of a type is a file such as 1.0.0.json");
        assertThatThrownBy(() -> ArtifactTypeFiles.read(directory.resolve("missing")))
                .isInstanceOf(NoSuchFileException.class);
    }

    @Test
    void ignoresHiddenFiles() throws IOException {
        write("report/1.0.0.json", "{}");
        write(".DS_Store", "x");
        write("report/.hidden", "x");

        assertThat(ArtifactTypeFiles.read(directory)).hasSize(1);
    }

    private void write(String name, String content) throws IOException {
        var file = directory.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private static byte[] bytes(String json) {
        return json.getBytes(StandardCharsets.UTF_8);
    }
}
