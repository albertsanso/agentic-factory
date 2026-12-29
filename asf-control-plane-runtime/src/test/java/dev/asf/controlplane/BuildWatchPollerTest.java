package dev.asf.controlplane;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.asf.platform.messaging.Lease;
import java.time.Duration;
import java.util.List;
import org.albertsanso.commons.command.CommandBus;
import org.junit.jupiter.api.Test;

class BuildWatchPollerTest {

    private final CommandBus commands = mock(CommandBus.class);
    private final Lease lease = mock(Lease.class);
    private final BuildWatchPoller poller =
            new BuildWatchPoller(commands, List.of("a", "b", "c"), lease, Duration.ofMinutes(2));

    @Test
    void looksAtEveryBranchWhileItHoldsTheLeaseAlsoAfterAFailure() {
        when(lease.hold(BuildWatchPoller.LEASE, Duration.ofMinutes(4))).thenReturn(true);
        when(commands.push(any())).thenThrow(new IllegalStateException("down"));

        poller.poll();

        verify(commands, times(3)).push(any());
    }

    @Test
    void looksAtNothingWithoutTheLeaseAndStopsWhenItIsLost() {
        poller.poll();
        verify(commands, never()).push(any());

        when(lease.hold(eq(BuildWatchPoller.LEASE), any())).thenReturn(true, false);
        poller.poll();
        verify(commands, times(1)).push(any());
    }
}
