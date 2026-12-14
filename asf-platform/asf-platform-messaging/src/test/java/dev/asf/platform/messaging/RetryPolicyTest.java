package dev.asf.platform.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Duration;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class RetryPolicyTest {

    private final RetryPolicy retry = new RetryPolicy(20, Duration.ofSeconds(1), Duration.ofMinutes(5));

    @Test
    void doublesFromTheFirstDelayUpToTheMaximum() {
        assertThat(IntStream.rangeClosed(1, 11).mapToObj(retry::delayAfter).map(Duration::toSeconds))
                .containsExactly(1L, 2L, 4L, 8L, 16L, 32L, 64L, 128L, 256L, 300L, 300L);
    }

    @Test
    void waitsAboutAnHourBeforeAnEventIsSetAside() {
        // No wait follows the last attempt.
        assertThat(IntStream.range(1, retry.maxAttempts()).mapToObj(retry::delayAfter).reduce(Duration::plus))
                .contains(Duration.ofSeconds(3511));
    }

    @Test
    void doesNotOverflow() {
        var huge = Duration.ofSeconds(Long.MAX_VALUE);

        assertThat(retry.delayAfter(Integer.MAX_VALUE)).isEqualTo(Duration.ofMinutes(5));
        assertThat(new RetryPolicy(100, Duration.ofSeconds(1), huge).delayAfter(100)).isEqualTo(huge);
    }

    @Test
    void refusesValuesThatAreNotAboveZero() {
        var second = Duration.ofSeconds(1);
        assertThatIllegalArgumentException().isThrownBy(() -> new RetryPolicy(0, second, second));
        assertThatIllegalArgumentException().isThrownBy(() -> new RetryPolicy(1, Duration.ZERO, second));
        assertThatIllegalArgumentException().isThrownBy(() -> new RetryPolicy(1, second, second.negated()));
    }
}
