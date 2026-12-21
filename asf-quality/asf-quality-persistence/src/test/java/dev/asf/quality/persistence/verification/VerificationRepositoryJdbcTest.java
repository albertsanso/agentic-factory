package dev.asf.quality.persistence.verification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.Severity;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import dev.asf.quality.api.StageVerified;
import dev.asf.quality.api.Verdict;
import dev.asf.quality.core.domain.model.Criteria;
import dev.asf.quality.core.domain.model.Verification;
import dev.asf.quality.core.domain.model.VerificationStatus;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The table of verifications, against PostgreSQL. */
class VerificationRepositoryJdbcTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MICROS);
    private static final WorkItemId WORK = new WorkItemId(UUID.randomUUID());

    private static JdbcClient jdbc;
    private final Outbox outbox = mock(Outbox.class);
    private final VerificationRepositoryJdbc repository = new VerificationRepositoryJdbc(jdbc, outbox);

    @BeforeAll
    static void start() {
        POSTGRES.start();
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas("quality")
                .defaultSchema("quality")
                .locations("classpath:db/migration/quality")
                .load()
                .migrate();
        jdbc = JdbcClient.create(
                new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
    }

    @AfterAll
    static void stop() {
        POSTGRES.stop();
    }

    @BeforeEach
    void empty() {
        jdbc.sql("delete from quality.verification").update();
    }

    @Test
    void aRepeatedRequestCreatesOneAndItsCriteriaReadBack() {
        var id = UUID.randomUUID();
        repository.insertIfAbsent(requested(id));
        repository.insertIfAbsent(requested(id));

        var stored = repository.findByWorkItem(WORK);

        assertEquals(1, stored.size());
        assertEquals(
                new Criteria(Set.of(QualityCheck.SECRETS, QualityCheck.TESTS), Severity.HIGH, 80),
                stored.getFirst().criteria());
    }

    @Test
    void anExpiredLeaseIsClaimedAgainAndAHeldOneIsNot() {
        var id = UUID.randomUUID();
        repository.insertIfAbsent(requested(id));

        assertTrue(repository.updateNextClaimable(NOW, v -> v.claim(NOW, NOW.plusSeconds(60))).isPresent());
        assertTrue(repository.updateNextClaimable(NOW, v -> v.claim(NOW, NOW.plusSeconds(60))).isEmpty());
        var later = NOW.plusSeconds(61);
        var again = repository.updateNextClaimable(later, v -> v.claim(later, later.plusSeconds(60)));

        assertEquals(2, again.orElseThrow().attempts());
    }

    @Test
    void theResultIsStoredWithItsEvent() {
        var id = UUID.randomUUID();
        repository.insertIfAbsent(requested(id));
        repository.updateNextClaimable(NOW, v -> v.claim(NOW, NOW.plusSeconds(60)));
        var artifact = UUID.randomUUID();

        repository.update(id, v -> v.finish(1, VerificationStatus.FAILED, artifact, "why", NOW));

        var stored = repository.find(id).orElseThrow();
        assertEquals(VerificationStatus.FAILED, stored.status());
        assertEquals(artifact, stored.artifactId());
        var published = ArgumentCaptor.forClass(StageVerified.class);
        verify(outbox).append(published.capture());
        assertEquals(Verdict.FAILED, published.getValue().verdict());
    }

    @Test
    void aWithdrawnOnePublishesNothing() {
        var id = UUID.randomUUID();
        repository.insertIfAbsent(requested(id));
        repository.updateNextClaimable(NOW, v -> v.claim(NOW, NOW.plusSeconds(60)));

        repository.updateUnfinished(WORK, Verification::withdraw);
        repository.update(id, v -> v.finish(1, VerificationStatus.PASSED, UUID.randomUUID(), "late", NOW));

        assertEquals(VerificationStatus.WITHDRAWN, repository.find(id).orElseThrow().status());
        verify(outbox, never()).append(any());
    }

    private static Verification requested(UUID id) {
        return Verification.request(
                id,
                WORK,
                new RunId(UUID.randomUUID()),
                "test",
                new Criteria(Set.of(QualityCheck.SECRETS, QualityCheck.TESTS), Severity.HIGH, 80),
                NOW);
    }
}
