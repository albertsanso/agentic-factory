package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.testcontainers.postgresql.PostgreSQLContainer;

class IdentityTest {

    @TempDir
    Path directory;

    @Test
    void doesNotStartWithoutItsKey() {
        var identities = Identities.in(directory);
        var key = directory.resolve("missing.key");

        try (var postgres = new PostgreSQLContainer("postgres:17-alpine")) {
            postgres.start();
            assertThatThrownBy(() -> new SpringApplicationBuilder(ControlPlaneApplication.class)
                    .run(
                            "--server.port=0",
                            "--spring.datasource.url=" + postgres.getJdbcUrl(),
                            "--spring.datasource.username=" + postgres.getUsername(),
                            "--spring.datasource.password=" + postgres.getPassword(),
                            "--asf.workflows-dir=../config/workflows",
                            "--asf.agents-dir=../config/agents",
                            "--asf.policies-dir=../config/policies",
                            "--asf.quality-file=../config/quality.yaml",
                            "--asf.service-public-keys-dir=" + identities.publicKeys(),
                            "--asf.users-file=" + identities.users(),
                            "--asf.service-key-file=" + key))
                    .hasStackTraceContaining("The key file " + key + " is missing");
        }
    }
}
