package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.quality.core.ClaimedVerification;
import dev.asf.quality.core.application.claimverification.ClaimVerificationCommand;
import dev.asf.quality.core.application.evaluateverification.EvaluateVerificationCommand;
import dev.asf.quality.core.application.renewverification.RenewVerificationCommand;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommand;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.junit.jupiter.api.Test;

class VerificationSweepTest {

    private static final UUID HANGING = new UUID(0, 1);
    private static final UUID SECOND = new UUID(0, 2);

    private final ConcurrentLinkedQueue<ClaimedVerification> waiting = new ConcurrentLinkedQueue<>(
            List.of(new ClaimedVerification(HANGING, 1), new ClaimedVerification(SECOND, 1)));
    private final CountDownLatch release = new CountDownLatch(1);
    private final CountDownLatch secondDone = new CountDownLatch(1);
    private final List<UUID> renewed = new CopyOnWriteArrayList<>();

    private final CommandBus commands = new CommandBus() {
        @Override
        public void registerHandler(DomainCommandHandler handler) {
            throw new UnsupportedOperationException();
        }

        @Override
        public DomainCommandResponse push(DomainCommand command) {
            if (command instanceof ClaimVerificationCommand) {
                return DomainCommandResponse.successResponse(waiting.poll());
            }
            if (command instanceof RenewVerificationCommand renew) {
                renewed.add(renew.verificationId());
            }
            if (command instanceof EvaluateVerificationCommand evaluate) {
                if (evaluate.verificationId().equals(HANGING)) {
                    try {
                        release.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                } else {
                    secondDone.countDown();
                }
            }
            return DomainCommandResponse.successResponse(null);
        }
    };

    @Test
    void aCheckThatHangsDelaysNeitherTheTickNorASecondVerification() throws InterruptedException {
        var sweep = new VerificationSweep(commands, Duration.ofSeconds(1), 2);
        try {
            var started = System.nanoTime();

            // The outbox relay shares the thread of the tick, which therefore returns at once.
            sweep.sweep();

            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(1));
            assertThat(secondDone.await(5, TimeUnit.SECONDS)).isTrue();
            sweep.sweep();
            assertThat(renewed).contains(HANGING);
        } finally {
            release.countDown();
            sweep.stop();
        }
    }
}
