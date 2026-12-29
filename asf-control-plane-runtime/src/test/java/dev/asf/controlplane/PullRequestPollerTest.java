package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.changedelivery.core.application.checkpullrequest.CheckPullRequestCommand;
import dev.asf.changedelivery.core.application.findfollowed.FindFollowedQuery;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Lease;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.albertsanso.commons.query.DomainQuery;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

class PullRequestPollerTest {

    private static final WorkItemId FIRST = new WorkItemId(new UUID(0, 1));
    private static final WorkItemId SECOND = new WorkItemId(new UUID(0, 2));
    private static final WorkItemId THIRD = new WorkItemId(new UUID(0, 3));

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    private static JdbcClient jdbc;

    private final List<WorkItemId> checked = new ArrayList<>();
    private final Lease mine = new Lease(jdbc);
    private final Lease other = new Lease(jdbc);

    @BeforeAll
    static void startDatabase() {
        POSTGRES.start();
        var dataSource = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        Flyway.configure()
                .dataSource(dataSource)
                .schemas("platform")
                .defaultSchema("platform")
                .locations("classpath:db/migration/platform")
                .load()
                .migrate();
        jdbc = JdbcClient.create(dataSource);
    }

    @AfterAll
    static void stopDatabase() {
        POSTGRES.stop();
    }

    @BeforeEach
    void freeLease() {
        jdbc.sql("delete from platform.lease").update();
    }

    private CommandBus commands(WorkItemId failing) {
        var bus = org.mockito.Mockito.mock(CommandBus.class);
        org.mockito.Mockito.when(bus.push(org.mockito.ArgumentMatchers.any())).thenAnswer(call -> {
            // The poller also forgets old builds and prepares diagnoses again.
            if (!(call.getArgument(0) instanceof CheckPullRequestCommand command)) {
                return DomainCommandResponse.successResponse(null);
            }
            var id = command.workItemId();
            if (id.equals(failing)) {
                throw new IllegalStateException("the database is down for this one");
            }
            checked.add(id);
            return DomainCommandResponse.successResponse(id);
        });
        return bus;
    }

    @SuppressWarnings("unchecked")
    private static QueryBus followed(List<WorkItemId> ids) {
        var bus = org.mockito.Mockito.mock(QueryBus.class);
        org.mockito.Mockito.when(bus.push(org.mockito.ArgumentMatchers.any(DomainQuery.class)))
                .thenAnswer(call -> DomainQueryResponse.sucessResponse(
                        call.getArgument(0) instanceof dev.asf.changedelivery.core.application.findfollowed.FindFollowedQuery
                                ? ids
                                : List.of()));
        return bus;
    }

    @Test
    void checksEveryFollowedPullRequest() {
        new PullRequestPoller(commands(null), followed(List.of(FIRST, SECOND)), mine, Duration.ofMinutes(2)).poll();

        assertThat(checked).containsExactly(FIRST, SECOND);
    }

    @Test
    void aCheckThatThrowsDoesNotStopTheOthers() {
        new PullRequestPoller(commands(SECOND), followed(List.of(FIRST, SECOND, THIRD)), mine, Duration.ofMinutes(2)).poll();

        assertThat(checked).containsExactly(FIRST, THIRD);
    }

    @Test
    void looksAtNothingWhileAnotherReplicaHoldsTheLeaseAndTakesOverOnceItExpired() {
        other.hold(PullRequestPoller.LEASE, Duration.ofMinutes(4));
        var poller = new PullRequestPoller(
                commands(null), followed(List.of(FIRST, SECOND)), mine, Duration.ofMinutes(2));

        poller.poll();
        assertThat(checked).isEmpty();

        expire();
        poller.poll();
        assertThat(checked).containsExactly(FIRST, SECOND);
        assertThat(other.hold(PullRequestPoller.LEASE, Duration.ofMinutes(4))).isFalse();
    }

    @Test
    void aLeaseThatIsLostEndsTheRound() {
        var commands = org.mockito.Mockito.mock(CommandBus.class);
        org.mockito.Mockito.when(commands.push(org.mockito.ArgumentMatchers.any())).thenAnswer(call -> {
            var id = call.<CheckPullRequestCommand>getArgument(0).workItemId();
            checked.add(id);
            if (id.equals(SECOND)) {
                // This one took so long that the lease expired and another replica took it.
                expire();
                other.hold(PullRequestPoller.LEASE, Duration.ofMinutes(4));
            }
            return DomainCommandResponse.successResponse(id);
        });

        new PullRequestPoller(
                        commands, followed(List.of(FIRST, SECOND, THIRD)), mine, Duration.ofMinutes(2))
                .poll();

        assertThat(checked).containsExactly(FIRST, SECOND);
    }

    private static void expire() {
        jdbc.sql("update platform.lease set held_until = now() - interval '1 second'").update();
    }

    @Test
    void refusesAnIntervalUnderThirtySecondsAndNamesTheSetting() {
        assertThatThrownBy(() -> new PullRequestPoller(commands(null), followed(List.of()), mine, Duration.ofSeconds(29)))
                .hasMessageContaining("ASF_GITHUB_POLL_INTERVAL")
                .hasMessageContaining("at least 30 seconds");
        new PullRequestPoller(commands(null), followed(List.of()), mine, Duration.ofSeconds(30));
    }

    @Test
    void onlyAPlatformOnThisMachineMayBeLookedAtMoreOften() {
        for (var local : List.of("http://localhost:4000", "http://127.0.0.1:4000", "http://[::1]:4000")) {
            assertThat(PullRequestPoller.minimum(local)).as(local).isEqualTo(Duration.ofSeconds(1));
        }
        for (var remote : List.of(
                "https://api.github.com",
                "https://github.example.com/api/v3",
                "https://localhost.example.com",
                "http://10.0.0.1:4000")) {
            assertThat(PullRequestPoller.minimum(remote)).as(remote).isEqualTo(Duration.ofSeconds(30));
        }
    }
}
