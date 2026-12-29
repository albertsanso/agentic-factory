package dev.asf.platform.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LeaseTest {

    private static final Duration LONG = Duration.ofMinutes(5);

    private final OutboxDatabase database = new OutboxDatabase();
    private final Lease mine = new Lease(database.jdbc);
    private final Lease other = new Lease(database.jdbc);

    @BeforeEach
    void noLeases() {
        database.migrate("latest");
    }

    @Test
    void aFreeLeaseIsTakenAndKeptFromOthersUntilItExpires() {
        assertThat(mine.hold("work", LONG)).isTrue();
        assertThat(other.hold("work", LONG)).isFalse();
        assertThat(other.hold("other work", LONG)).isTrue();

        database.jdbc
                .sql("update platform.lease set held_until = now() - interval '1 second' where name = 'work'")
                .update();

        assertThat(other.hold("work", LONG)).isTrue();
        assertThat(mine.hold("work", LONG)).isFalse();
    }

    @Test
    void theHolderRenewsIt() {
        assertThat(mine.hold("work", Duration.ofMinutes(1))).isTrue();
        assertThat(mine.hold("work", Duration.ofMinutes(10))).isTrue();

        assertThat(database.jdbc
                        .sql("select held_until > now() + interval '9 minutes' from platform.lease")
                        .query(Boolean.class)
                        .single())
                .isTrue();
    }

    @Test
    void ofTwoThatAskAtOnceOneGetsIt() throws Exception {
        try (var threads = Executors.newFixedThreadPool(2)) {
            for (var i = 0; i < 50; i++) {
                var name = "work " + i;
                var start = new CyclicBarrier(2);
                var held = 0;
                for (var answer : threads.invokeAll(List.<Callable<Boolean>>of(
                        () -> {
                            start.await();
                            return mine.hold(name, LONG);
                        },
                        () -> {
                            start.await();
                            return other.hold(name, LONG);
                        }))) {
                    held += answer.get() ? 1 : 0;
                }
                assertThat(held).isOne();
            }
        }
    }

    @Test
    void anOrderlyStopReleasesOnlyWhatThisProcessHolds() {
        mine.hold("work", LONG);
        other.hold("other work", LONG);

        mine.releaseAll();

        assertThat(other.hold("work", LONG)).isTrue();
        assertThat(mine.hold("other work", LONG)).isFalse();
    }

    @Test
    void refusesADurationThatIsNotAboveZero() {
        assertThatIllegalArgumentException().isThrownBy(() -> mine.hold("work", Duration.ZERO));
    }

    @Test
    void whatRunsUnderTheStartLockNeverOverlapsAlsoAfterAFailure() throws Exception {
        var lock = new StartLock(database.dataSource);
        var running = new AtomicInteger();
        var most = new AtomicInteger();
        Callable<Void> start = () -> {
            try {
                lock.run(() -> {
                    most.accumulateAndGet(running.incrementAndGet(), Math::max);
                    try {
                        Thread.sleep(50);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    running.decrementAndGet();
                    throw new IllegalArgumentException("a wrong definition");
                });
            } catch (IllegalArgumentException expected) {
                // The next one must still get the lock.
            }
            return null;
        };
        try (var threads = Executors.newFixedThreadPool(4)) {
            for (var done : threads.invokeAll(List.of(start, start, start, start))) {
                done.get();
            }
        }
        assertThat(most).hasValue(1);
    }
}
