package dev.asf.platform.portal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

class SessionStoreTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    private static final byte[] TOKEN = Sha256.of("asf_token");

    private static JdbcClient jdbc;
    private static SessionStore sessions;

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
        sessions = new SessionStore(
                jdbc, new TransactionTemplate(new DataSourceTransactionManager(dataSource)), Duration.ofHours(12));
    }

    @AfterAll
    static void stop() {
        POSTGRES.stop();
    }

    @BeforeEach
    void empty() {
        jdbc.sql("delete from portal.session").update();
    }

    @Test
    void aSessionIsFoundUntilItsEndAndNotAfter() {
        var value = sessions.start(TOKEN);
        assertThat(sessions.tokenHashOf(value)).hasValueSatisfying(hash -> assertThat(hash).isEqualTo(TOKEN));
        assertThat(jdbc.sql("select ends_at - started_at = interval '12 hours' from portal.session")
                        .query(Boolean.class)
                        .single())
                .isTrue();

        endIn("1 minute");
        assertThat(sessions.tokenHashOf(value)).isPresent();
        endIn("0 seconds");
        assertThat(sessions.tokenHashOf(value)).isEmpty();
    }

    @Test
    void readingDoesNotExtendASession() {
        var value = sessions.start(TOKEN);
        var end = jdbc.sql("select ends_at from portal.session").query(java.time.OffsetDateTime.class).single();

        sessions.tokenHashOf(value);

        assertThat(jdbc.sql("select ends_at from portal.session").query(java.time.OffsetDateTime.class).single())
                .isEqualTo(end);
    }

    @Test
    void aNewSessionRemovesThoseThatEndedAndNoOther() {
        sessions.start(TOKEN);
        endIn("-1 second");
        var other = sessions.start(TOKEN);
        assertThat(rows()).isEqualTo(1);

        var third = sessions.start(TOKEN);

        assertThat(rows()).isEqualTo(2);
        assertThat(sessions.tokenHashOf(other)).isPresent();
        assertThat(sessions.tokenHashOf(third)).isPresent();
    }

    @Test
    void signingOutEndsOnlyThisSession() {
        var one = sessions.start(TOKEN);
        var other = sessions.start(TOKEN);

        sessions.end(one);

        assertThat(sessions.tokenHashOf(one)).isEmpty();
        assertThat(sessions.tokenHashOf(other)).isPresent();
    }

    @Test
    void noRowHoldsAValueThatCouldBeUsed() {
        var value = sessions.start(TOKEN);

        var row = jdbc.sql("select s::text from portal.session s").query(String.class).single();
        var bytes = jdbc.sql("select value_sha256 || token_sha256 from portal.session")
                .query((found, _) -> found.getBytes(1))
                .single();

        assertThat(value).startsWith("asfs_").hasSize(5 + 64);
        assertThat(row).doesNotContain(value, value.substring(5), "asf_token");
        assertThat(new String(bytes, StandardCharsets.ISO_8859_1)).doesNotContain(value, "asf_token");
        // The hash is no value either.
        assertThat(sessions.tokenHashOf("asfs_" + java.util.HexFormat.of().formatHex(Sha256.of(value)))).isEmpty();
    }

    @Test
    void refusesALengthThatIsNotAboveZero() {
        assertThatThrownBy(() -> new SessionStore(jdbc, null, Duration.ZERO))
                .hasMessageContaining("ASF_PORTAL_SESSION");
    }

    private static void endIn(String interval) {
        jdbc.sql("update portal.session set ends_at = now() + cast(? as interval)").param(interval).update();
    }

    private static long rows() {
        return jdbc.sql("select count(*) from portal.session").query(Long.class).single();
    }
}
