package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.asf.issuetracking.core.IssueRound;
import dev.asf.issuetracking.core.application.lookatissues.LookAtIssuesCommand;
import dev.asf.issuetracking.core.domain.model.RefusalReason;
import dev.asf.issuetracking.core.domain.model.TrackedRepository;
import dev.asf.platform.messaging.Lease;
import dev.asf.platform.observability.FactoryMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.albertsanso.commons.query.QueryBus;
import org.junit.jupiter.api.Test;

class IssueSweepTest {

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final FactoryMetrics metrics =
            new FactoryMetrics(meters, null, Map::of, Runnable::run, Clock.systemUTC());
    private final CommandBus commands = mock(CommandBus.class);
    private final Lease lease = mock(Lease.class);
    private final IssueSettings settings = new IssueSettings(List.of(
            new TrackedRepository("first", "acme/first", "factory", 5),
            new TrackedRepository("second", "acme/second", "factory", 5)));

    private IssueIntakeSweep intake() {
        when(lease.hold(any(), any())).thenReturn(true);
        return new IssueIntakeSweep(commands, settings, lease, Duration.ofMinutes(2), metrics);
    }

    @Test
    void aRepositoryThatFailsDoesNotStopTheOthersAndWhatStartedIsCounted() {
        var looked = new ArrayList<String>();
        when(commands.push(any())).thenAnswer(call -> {
            if (call.getArgument(0) instanceof LookAtIssuesCommand look) {
                looked.add(look.repository().name());
                if (look.repository().name().equals("first")) {
                    throw new IllegalStateException("GitHub is down");
                }
                return DomainCommandResponse.successResponse(
                        new IssueRound(2, List.of(RefusalReason.EDITED)));
            }
            return DomainCommandResponse.successResponse(null);
        });

        intake().round();

        assertThat(looked).containsExactly("first", "second");
        assertThat(meters.counter("asf.issue.started", "repository", "second").count()).isEqualTo(2);
        assertThat(meters.counter("asf.issue.refused", "repository", "second", "reason", "edited").count())
                .isEqualTo(1);
        metrics.issueCommentFailed("second");
        assertThat(meters.counter("asf.issue.comment_failed", "repository", "second").count()).isEqualTo(1);
    }

    @Test
    void aSlowTrackerHoldsUpNothingButItsOwnThread() throws InterruptedException {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var threads = new CopyOnWriteArrayList<String>();
        when(commands.push(any())).thenAnswer(_ -> {
            threads.add(Thread.currentThread().getName());
            entered.countDown();
            release.await(10, TimeUnit.SECONDS);
            return DomainCommandResponse.successResponse(null);
        });
        var sweep = intake();

        // Returns at once, however long GitHub takes, and starts no second round beside the first.
        sweep.sweep();
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
        sweep.sweep();

        assertThat(threads).hasSize(1);
        assertThat(threads.getFirst()).startsWith("issue-intake-");
        release.countDown();
        sweep.stop();
    }

    @Test
    void anImpossibleIntervalStopsTheStart() {
        assertThatThrownBy(() -> new IssueReportSweep(
                        commands, mock(QueryBus.class), settings, lease, Duration.ZERO, metrics))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ASF_ISSUE_REPORT_INTERVAL");
    }
}
