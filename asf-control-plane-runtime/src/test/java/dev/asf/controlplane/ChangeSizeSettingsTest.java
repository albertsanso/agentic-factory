package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Starts that must fail. */
class ChangeSizeSettingsTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @TempDir
    static Path directory;

    @BeforeAll
    static void startDatabase() {
        POSTGRES.start();
    }

    @AfterAll
    static void stopDatabase() {
        POSTGRES.stop();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "101MB"})
    void doesNotStartWithALimitOutsideItsBounds(String value) {
        assertThatThrownBy(() -> new SpringApplicationBuilder(ControlPlaneApplication.class)
                        .run(Identities.in(directory).and(
                                "--server.port=0",
                                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                                "--spring.datasource.username=" + POSTGRES.getUsername(),
                                "--spring.datasource.password=" + POSTGRES.getPassword(),
                                "--asf.workflows-dir=../config/workflows",
                                "--asf.agents-dir=../config/agents",
                                "--asf.policies-dir=../config/policies",
                                "--asf.quality-file=../config/quality.yaml",
                                "--asf.max-change-size=" + value))
                        .close())
                .hasStackTraceContaining("asf.max-change-size (ASF_MAX_CHANGE_SIZE) must be between 1KB and 100MB");
    }
}
