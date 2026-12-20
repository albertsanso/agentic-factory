package dev.asf.agentworker.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.agentworker.core.application.workonce.WorkOnceCommand;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.albertsanso.commons.command.SynchronousCommandBus;
import org.junit.jupiter.api.Test;

class WorkerPoolTest {

    /** Stands for {@code RunWorker}: claims a run, works on it, reports it, unless interrupted. */
    static class Work extends DomainCommandHandler<WorkOnceCommand> {

        final AtomicInteger claims = new AtomicInteger();
        final AtomicInteger reported = new AtomicInteger();
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch finish = new CountDownLatch(1);
        final boolean hasRun;

        Work(boolean hasRun) {
            this.hasRun = hasRun;
        }

        @Override
        public DomainCommandResponse handle(WorkOnceCommand command) {
            claims.incrementAndGet();
            if (!hasRun || claims.get() > 1) {
                return DomainCommandResponse.successResponse(false);
            }
            started.countDown();
            try {
                finish.await();
                reported.incrementAndGet();
                return DomainCommandResponse.successResponse(true);
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
                return DomainCommandResponse.failResponse("Interrupted");
            }
        }
    }

    private static WorkerPool pool(Work work, Duration limit) {
        return new WorkerPool(
                new SynchronousCommandBus(java.util.List.of(work)),
                Executors.newVirtualThreadPerTaskExecutor(),
                1,
                Duration.ofHours(1),
                limit);
    }

    @Test
    void anIdlePoolEndsAtOnce() {
        var work = new Work(false);
        var pool = pool(work, Duration.ofHours(1));
        pool.start();

        var begin = System.nanoTime();
        pool.stop();

        assertThat(Duration.ofNanos(System.nanoTime() - begin)).isLessThan(Duration.ofSeconds(5));
    }

    @Test
    void aRunThatEndsInTimeIsReported() throws Exception {
        var work = new Work(true);
        var pool = pool(work, Duration.ofSeconds(30));
        pool.start();
        assertThat(work.started.await(5, TimeUnit.SECONDS)).isTrue();

        var stopped = new CountDownLatch(1);
        pool.stop(stopped::countDown);
        assertThat(stopped.await(300, TimeUnit.MILLISECONDS)).as("still waits for the run").isFalse();
        work.finish.countDown();

        assertThat(stopped.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(work.reported.get()).isEqualTo(1);
    }

    @Test
    void aRunBeyondTheLimitIsInterruptedAndNotReported() throws Exception {
        var work = new Work(true);
        var pool = pool(work, Duration.ofMillis(300));
        pool.start();
        assertThat(work.started.await(5, TimeUnit.SECONDS)).isTrue();

        pool.stop();

        assertThat(work.reported.get()).isZero();
    }

    @Test
    void nothingIsClaimedAfterTheStop() throws Exception {
        var work = new Work(true);
        var pool = pool(work, Duration.ofSeconds(30));
        pool.start();
        assertThat(work.started.await(5, TimeUnit.SECONDS)).isTrue();
        var stopped = new CountDownLatch(1);
        pool.stop(stopped::countDown);
        work.finish.countDown();
        assertThat(stopped.await(5, TimeUnit.SECONDS)).isTrue();

        assertThat(work.claims.get()).isEqualTo(1);
    }

    @Test
    void aLimitAboveZeroIsRequired() {
        assertThatThrownBy(() -> pool(new Work(false), Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("shutdown-limit");
    }
}
