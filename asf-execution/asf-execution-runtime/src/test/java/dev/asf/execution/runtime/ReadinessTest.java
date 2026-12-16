package dev.asf.execution.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "management.server.port=0")
@DirtiesContext
class ReadinessTest {

    @TempDir
    static Path directory;

    private static Path identities;

    private static synchronized Path identities() {
        if (identities == null) {
            identities = Identities.in(directory);
        }
        return identities;
    }

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add("asf.service-public-keys-dir", () -> identities().resolve("public-keys").toString());
        registry.add("asf.sandbox.container-cli", () -> containerTool().toString());
    }

    /** Answers like a container tool as long as the file beside it is there. */
    private static Path containerTool() {
        try {
            var tool = directory.resolve("tool");
            Files.writeString(directory.resolve("running"), "");
            Files.writeString(tool, "#!/bin/sh\ntest -f '" + directory.resolve("running") + "'\n");
            tool.toFile().setExecutable(true);
            return tool;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @LocalManagementPort
    int management;

    @Test
    void isReadyWhileTheContainerToolAnswers() throws IOException {
        assertThat(status("/actuator/health/readiness")).isEqualTo(200);

        Files.delete(directory.resolve("running"));

        assertThat(status("/actuator/health/readiness")).isEqualTo(503);
        assertThat(status("/actuator/health/liveness")).isEqualTo(200);
    }

    private int status(String path) {
        return RestClient.create("http://127.0.0.1:" + management)
                .get()
                .uri(path)
                .exchange((_, response) -> response.getStatusCode().value());
    }
}
