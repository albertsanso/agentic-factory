package dev.asf.platform.portal;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.platform.web.Caller;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.testcontainers.postgresql.PostgreSQLContainer;

@ExtendWith(OutputCaptureExtension.class)
class SignatureTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    private static final String PASSWORD = "correct horse battery";
    private static final String SUBJECT = "gate:1";

    private static JdbcClient jdbc;

    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-01-01T00:00:00Z"));
    private final Clock clock = new Clock() {
        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    };

    private final PortalUsers users = new PortalUsers() {
        @Override
        public Optional<PortalUser> signIn(String name, String password) {
            return name.equals("ada") && password.equals(PASSWORD)
                    ? Optional.of(new PortalUser(
                            new Caller("ada", "user ada", List.of()), "requester", List.of(), new byte[32]))
                    : Optional.empty();
        }

        @Override
        public boolean canSign(String name) {
            return name.equals("ada");
        }

        @Override
        public Optional<PortalUser> bySessionKey(byte[] key) {
            return Optional.empty();
        }

        @Override
        public Optional<PortalUser> byName(String name) {
            return Optional.empty();
        }
    };

    private SignatureStore signatures;
    private SignatureController controller;

    @BeforeAll
    static void migrate() {
        POSTGRES.start();
        var dataSource = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        Flyway.configure()
                .dataSource(dataSource)
                .schemas("portal")
                .defaultSchema("portal")
                .locations("classpath:db/migration/portal")
                .load()
                .migrate();
        jdbc = JdbcClient.create(dataSource);
    }

    @AfterAll
    static void stop() {
        POSTGRES.stop();
    }

    @BeforeEach
    void start() {
        jdbc.sql("delete from portal.signature_confirmation").update();
        signatures = new SignatureStore(jdbc, clock);
        controller = new SignatureController(signatures, users, new SignInLimit(clock));
    }

    @Test
    void confirmsOnceForThePersonSubjectAndContent() {
        var value = confirmed("ada", PASSWORD);

        assertThat(signatures.redeem(value, "bob", SUBJECT, "d1")).isFalse();
        assertThat(signatures.redeem(value, "ada", "gate:2", "d1")).isFalse();
        assertThat(signatures.redeem(value, "ada", SUBJECT, "d2")).isFalse();
        assertThat(signatures.redeem("asfc_other", "ada", SUBJECT, "d1")).isFalse();
        assertThat(signatures.redeem(null, "ada", SUBJECT, "d1")).isFalse();
        assertThat(signatures.redeem(value, "ada", SUBJECT, "d1")).isTrue();
        assertThat(signatures.redeem(value, "ada", SUBJECT, "d1")).isFalse();
    }

    @Test
    void confirmsForTwoMinutes() {
        var late = confirmed("ada", PASSWORD);
        var inTime = confirmed("ada", PASSWORD);

        now.set(now.get().plus(Duration.ofSeconds(119)));
        assertThat(signatures.redeem(inTime, "ada", SUBJECT, "d1")).isTrue();
        now.set(now.get().plusSeconds(1));
        assertThat(signatures.redeem(late, "ada", SUBJECT, "d1")).isFalse();
    }

    @Test
    void countsOnceForTwoUsesAtOnce() throws Exception {
        for (int round = 0; round < 10; round++) {
            var value = confirmed("ada", PASSWORD);
            try (var threads = Executors.newFixedThreadPool(2)) {
                var uses = IntStream.range(0, 2)
                        .mapToObj(_ -> threads.submit(() -> signatures.redeem(value, "ada", SUBJECT, "d1")))
                        .toList();
                assertThat(uses.get(0).get() ^ uses.get(1).get()).isTrue();
            }
        }
    }

    @Test
    void refusesAWrongPasswordAndMakesGuessingWaitAsAtTheSignIn(CapturedOutput output) {
        for (int i = 0; i < SignInLimit.FAILURES; i++) {
            assertThat(status("ada", "wrong " + PASSWORD)).isEqualTo(403);
        }

        assertThat(status("ada", PASSWORD)).isEqualTo(429);
        now.set(now.get().plus(SignInLimit.PAUSE));
        assertThat(status("ada", PASSWORD)).isEqualTo(200);
        assertThat(output).doesNotContain(PASSWORD);
        assertThat(new SignatureController.Request(PASSWORD, SUBJECT, "d1").toString()).doesNotContain(PASSWORD);
    }

    @Test
    void refusesATokenAlsoWithTheRightPassword() {
        var request = session();
        request.addHeader("Authorization", "Bearer asf_token");

        assertThat(confirm("ada", PASSWORD, request).getStatusCode().value()).isEqualTo(403);
        assertThat(confirm("ada", PASSWORD, new MockHttpServletRequest()).getStatusCode().value()).isEqualTo(403);
    }

    @Test
    void tellsAUserWithoutAPasswordThatTheyNeedOne() {
        var answer = confirm("bob", PASSWORD, session());

        assertThat(answer.getStatusCode().value()).isEqualTo(403);
        assertThat(((ProblemDetail) answer.getBody()).getDetail()).contains("need a password");
    }

    private String confirmed(String name, String password) {
        var answer = confirm(name, password, session());
        return ((SignatureController.Response) answer.getBody()).signature();
    }

    private int status(String name, String password) {
        return confirm(name, password, session()).getStatusCode().value();
    }

    private ResponseEntity<?> confirm(String name, String password, MockHttpServletRequest request) {
        return controller.confirm(new SignatureController.Request(password, SUBJECT, "d1"), () -> name, request);
    }

    private static MockHttpServletRequest session() {
        var request = new MockHttpServletRequest();
        request.setCookies(new Cookie(SessionCookie.NAME, "asfs_value"));
        return request;
    }
}
