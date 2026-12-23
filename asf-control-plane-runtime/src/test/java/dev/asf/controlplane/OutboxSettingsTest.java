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
class OutboxSettingsTest {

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
        "max-attempts, 0, The attempts of an event must be above zero",
        "retry-delay, 0s, The retry delays must be above zero",
        "max-retry-delay, -1s, The retry delays must be above zero",
        "retention, 0d, The retention of events must be above zero",
        "cleanup-interval, 0s, asf.outbox.cleanup-interval must be above zero"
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
                                "--asf.outbox." + setting + "=" + value))
                        .close())
                .hasStackTraceContaining(message);
    }
}
