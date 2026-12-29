package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.changedelivery.core.application.checkpullrequest.CheckPullRequestCommand;
import dev.asf.changedelivery.core.application.findfollowed.FindFollowedQuery;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.albertsanso.commons.query.DomainQuery;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.junit.jupiter.api.Test;

class PullRequestPollerTest {

    private static final WorkItemId FIRST = new WorkItemId(new UUID(0, 1));
    private static final WorkItemId SECOND = new WorkItemId(new UUID(0, 2));
    private static final WorkItemId THIRD = new WorkItemId(new UUID(0, 3));

    private final List<WorkItemId> checked = new ArrayList<>();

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
        new PullRequestPoller(commands(null), followed(List.of(FIRST, SECOND)), Duration.ofMinutes(2)).poll();

        assertThat(checked).containsExactly(FIRST, SECOND);
    }

    @Test
    void aCheckThatThrowsDoesNotStopTheOthers() {
        new PullRequestPoller(commands(SECOND), followed(List.of(FIRST, SECOND, THIRD)), Duration.ofMinutes(2)).poll();

        assertThat(checked).containsExactly(FIRST, THIRD);
    }

    @Test
    void refusesAnIntervalUnderThirtySecondsAndNamesTheSetting() {
        assertThatThrownBy(() -> new PullRequestPoller(commands(null), followed(List.of()), Duration.ofSeconds(29)))
                .hasMessageContaining("ASF_GITHUB_POLL_INTERVAL")
                .hasMessageContaining("at least 30 seconds");
        new PullRequestPoller(commands(null), followed(List.of()), Duration.ofSeconds(30));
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
