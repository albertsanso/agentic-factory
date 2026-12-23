package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Starts that must fail. */
class TranscriptSettingsTest {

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
    @CsvSource({
        "retention, 0d, asf.transcripts.retention must be above zero",
        "retention, -1d, asf.transcripts.retention must be above zero",
        "sweep-interval, 0s, asf.transcripts.sweep-interval must be above zero"
    })
    void doesNotStartWithAValueThatIsNotAboveZero(String setting, String value, String message) {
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
                                "--asf.transcripts." + setting + "=" + value))
                        .close())
                .hasStackTraceContaining(message);
    }
}
