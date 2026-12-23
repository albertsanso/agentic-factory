package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.platform.security.ServiceName;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {
            "management.server.port=0",
            "asf.workflows-dir=../config/workflows",
            "asf.agents-dir=../config/agents",
            "asf.policies-dir=../config/policies",
            "asf.quality-file=../config/quality.yaml",
            // So that a probe of a database that is gone does not wait long.
            "spring.datasource.hikari.connection-timeout=1000",
            "spring.datasource.hikari.validation-timeout=500"
        })
@DirtiesContext
class ReadinessTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @TempDir
    static Path directory;

    private static Identities identities;

    private static synchronized Identities identities() {
        if (identities == null) {
            identities = Identities.in(directory);
        }
        return identities;
    }

    @BeforeAll
    static void startDatabase() {
        POSTGRES.start();
    }

    @AfterAll
    static void stopDatabase() {
        POSTGRES.stop();
    }

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add("asf.service-key-file", () -> identities().keyFile(ServiceName.CONTROL_PLANE).toString());
        registry.add("asf.service-public-keys-dir", () -> identities().publicKeys().toString());
        registry.add("asf.users-file", () -> identities().users().toString());
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl() + "&socketTimeout=2");
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @LocalManagementPort
    int management;

    @Test
    void isReadyOnlyWhileTheDatabaseAnswers() {
        assertThat(status("/actuator/health/readiness")).isEqualTo(200);
        var docker = POSTGRES.getDockerClient();

        docker.pauseContainerCmd(POSTGRES.getContainerId()).exec();
        try {
            assertThat(status("/actuator/health/readiness")).isEqualTo(503);
            assertThat(status("/actuator/health/liveness")).isEqualTo(200);
        } finally {
            docker.unpauseContainerCmd(POSTGRES.getContainerId()).exec();
        }

        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> assertThat(status("/actuator/health/readiness")).isEqualTo(200));
    }

    private int status(String path) {
        return RestClient.create("http://127.0.0.1:" + management)
                .get()
                .uri(path)
                .exchange((_, response) -> response.getStatusCode().value());
    }
}
