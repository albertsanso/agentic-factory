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

/** With the cluster chosen, readiness asks the cluster, and the container tool is never used. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "management.server.port=0")
@DirtiesContext
class ClusterReadinessTest {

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
        registry.add("asf.sandbox.platform", () -> "kubernetes");
        registry.add("asf.sandbox.kubernetes.kubeconfig", () -> directory.resolve("kubeconfig").toString());
        registry.add("asf.sandbox.kubernetes.kubectl", () -> program("kubectl", "test -f '" + answering() + "'"));
        registry.add("asf.sandbox.container-cli", () -> program("tool", "touch '" + directory.resolve("used") + "'"));
    }

    private static Path answering() {
        return directory.resolve("answering");
    }

    /** The cluster answers as long as the file is there; refusing a token fails the same way, with exit code 1. */
    private static String program(String name, String script) {
        try {
            var program = directory.resolve(name);
            Files.writeString(answering(), "");
            Files.writeString(program, "#!/bin/sh\n" + script + "\n");
            program.toFile().setExecutable(true);
            return program.toString();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @LocalManagementPort
    int management;

    @Test
    void isReadyWhileTheClusterAnswersAndStartsNothingWithTheContainerTool() throws IOException {
        assertThat(status("/actuator/health/readiness")).isEqualTo(200);

        Files.delete(answering());

        assertThat(status("/actuator/health/readiness")).isEqualTo(503);
        assertThat(status("/actuator/health/liveness")).isEqualTo(200);
        assertThat(directory.resolve("used")).doesNotExist();
    }

    private int status(String path) {
        return RestClient.create("http://127.0.0.1:" + management)
                .get()
                .uri(path)
                .exchange((_, response) -> response.getStatusCode().value());
    }
}
