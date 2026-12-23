package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Starts that must fail, or not need the GitHub App. */
class DeliverySettingsTest {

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

    private static void start(String... settings) {
        var base = Stream.of(
                "--server.port=0",
                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword(),
                "--asf.workflows-dir=../config/workflows",
                "--asf.agents-dir=../config/agents",
                "--asf.policies-dir=../config/policies",
                "--asf.quality-file=../config/quality.yaml");
        var arguments = Stream.concat(base, Stream.of(settings)).toArray(String[]::new);
        new SpringApplicationBuilder(ControlPlaneApplication.class)
                .run(Identities.in(directory).and(arguments))
                .close();
    }

    @ParameterizedTest
    @CsvSource({
        "'--asf.sandbox.repositories.api.github=not-a-slug', asf.sandbox.repositories.api.github must be owner/name",
        "'--asf.sandbox.repositories.api.github=acme/api --asf.sandbox.repositories.api.base=a..b', asf.sandbox.repositories.api.base is not a branch name",
        "'--asf.sandbox.repositories.api.github=acme/api --asf.sandbox.repositories.api.checks[0]=', asf.sandbox.repositories.api.checks must be a list of names of checks",
        "'--asf.sandbox.repositories.api.github=acme/api', ASF_GITHUB_APP_ID is missing",
        "'--asf.sandbox.repositories.api.github=acme/api --asf.github.app-id=1', ASF_GITHUB_APP_KEY_FILE is missing"
    })
    void doesNotStartWithAWrongOrIncompleteSetting(String settings, String message) {
        assertThatThrownBy(() -> start(settings.split(" ")))
                .hasStackTraceContaining(message)
                .hasStackTraceContaining(settings.contains("api") ? "'api'" : "");
    }

    @ParameterizedTest
    @CsvSource({"PT10S", "PT29S", "0s", "1ms"})
    void doesNotStartWithAPollIntervalUnderThirtySeconds(String interval) {
        assertThatThrownBy(() -> start("--asf.github.poll-interval=" + interval))
                .hasStackTraceContaining("ASF_GITHUB_POLL_INTERVAL")
                .hasStackTraceContaining("at least 30 seconds");
    }

    @Test
    void startsWithTheShortestPollInterval() {
        assertThatCode(() -> start("--asf.github.poll-interval=PT30S")).doesNotThrowAnyException();
    }

    @Test
    void aGithubOnThisMachineMayBeLookedAtMoreOftenButNotAllTheTime() {
        var local = "--asf.github.api-url=http://localhost:1";
        assertThatCode(() -> start(local, "--asf.github.poll-interval=PT1S")).doesNotThrowAnyException();
        assertThatThrownBy(() -> start(local, "--asf.github.poll-interval=0s"))
                .hasStackTraceContaining("ASF_GITHUB_POLL_INTERVAL")
                .hasStackTraceContaining("at least 1 seconds");
    }

    @Test
    void doesNotStartWithAKeyThatCannotBeRead() {
        var missing = directory.resolve("missing.pem");

        assertThatThrownBy(() -> start(
                        "--asf.sandbox.repositories.api.github=acme/api",
                        "--asf.github.app-id=1",
                        "--asf.github.app-key-file=" + missing))
                .hasStackTraceContaining("Repository 'api'")
                .hasStackTraceContaining("ASF_GITHUB_APP_KEY_FILE cannot be read: " + missing);
    }

    @Test
    void doesNotStartWithAKeyThatIsNotAKey() throws IOException {
        var junk = Files.writeString(directory.resolve("junk.pem"), "not a key");

        assertThatThrownBy(() -> start(
                        "--asf.sandbox.repositories.api.github=acme/api",
                        "--asf.github.app-id=1",
                        "--asf.github.app-key-file=" + junk))
                .hasStackTraceContaining("Repository 'api'")
                .hasStackTraceContaining("is not a valid RSA private key");
    }

    @Test
    void startsWithoutTheAppWhenNoRepositoryHasGithub() {
        assertThatCode(() -> start("--asf.sandbox.repositories.api.url=/home/me/api")).doesNotThrowAnyException();
    }

    /** Only the execution process reads the allow-list of a repository. */
    @Test
    void startsWithARepositoryThatHasAnEgressList() {
        assertThatCode(() -> start(
                        "--asf.sandbox.repositories.api.url=/home/me/api",
                        "--asf.sandbox.repositories.api.egress[0]=registry.npmjs.org"))
                .doesNotThrowAnyException();
    }
}
