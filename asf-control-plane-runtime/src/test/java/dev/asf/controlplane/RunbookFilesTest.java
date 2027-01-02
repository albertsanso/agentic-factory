package dev.asf.controlplane;

import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class RunbookFilesTest {

    private static final String VALID = """
            runbook: shop
            version: 1.0.0
            repository: shop
            actions:
              - id: rollback
                kind: rollback
                title: Deploy the previous version
                workflow: deploy.yml
                ref: main
                inputs: { commit: "${previousCommit}" }
            """;

    @TempDir
    Path directory;

    private final DeliveryTargets targets = repository -> repository.equals("shop")
            ? Optional.of(mock(DeliveryTarget.class))
            : Optional.empty();

    @Test
    void readsARunbookAndNoneWithoutADirectory() throws IOException {
        write("shop/1.0.0.yaml", VALID);

        assertThat(RunbookFiles.read(directory, targets)).singleElement()
                .satisfies(runbook -> assertThat(runbook.actions()).hasSize(1));
        assertThat(RunbookFiles.read(directory.resolve("none"), targets)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "runbook: shop|runbook: other",
        "version: 1.0.0|version: 1.0.1",
        "repository: shop|repository: nowhere",
        "kind: rollback|kind: reboot",
        "workflow: deploy.yml|workflow: ../deploy.yml",
        "ref: main|ref: ..",
        "title: Deploy the previous version|title: ''",
        "${previousCommit}|${alert}",
        "actions:|steps:",
        "id: rollback|id: Roll Back"
    })
    void anInvalidFileStopsTheStartAndIsNamed(String from, String to) throws IOException {
        write("shop/1.0.0.yaml", VALID.replace(from, to));

        assertThatThrownBy(() -> RunbookFiles.read(directory, targets))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("1.0.0.yaml");
    }

    private void write(String name, String content) throws IOException {
        var file = directory.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
