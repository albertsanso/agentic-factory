package dev.asf.platform.portal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.platform.portal.SignInLimit.TooManyAttemptsException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class SignInLimitTest {

    private Instant now = Instant.parse("2026-12-24T10:00:00Z");
    private final AtomicInteger checked = new AtomicInteger();
    private final SignInLimit limit = new SignInLimit(new Clock() {
        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }
    });

    private Optional<String> attempt(String name, boolean right) {
        return limit.check(name, () -> {
            checked.incrementAndGet();
            return right ? Optional.of(name) : Optional.empty();
        });
    }

    private void fail(String name, int times) {
        for (int i = 0; i < times; i++) {
            assertThat(attempt(name, false)).isEmpty();
        }
    }

    @Test
    void theRightPasswordIsNotEvenCheckedDuringThePause() {
        fail("ann", SignInLimit.FAILURES);
        checked.set(0);

        assertThatThrownBy(() -> attempt("ann", true)).isInstanceOf(TooManyAttemptsException.class);
        assertThat(checked).hasValue(0);
        assertThat(attempt("bob", true)).contains("bob");

        now = now.plus(SignInLimit.PAUSE);
        assertThat(attempt("ann", true)).contains("ann");
        // Forgotten once it was right.
        fail("ann", SignInLimit.FAILURES - 1);
        assertThat(attempt("ann", true)).contains("ann");
    }

    @Test
    void afterThePauseEachFurtherFailureStartsAnotherOne() {
        fail("ann", SignInLimit.FAILURES);
        now = now.plus(SignInLimit.PAUSE);
        fail("ann", 1);

        assertThatThrownBy(() -> attempt("ann", true)).isInstanceOf(TooManyAttemptsException.class);
    }

    @Test
    void aCheckThatFailsFreesItsPlace() {
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> limit.check("ann", () -> {
                        throw new IllegalStateException("no database");
                    }))
                    .isInstanceOf(IllegalStateException.class);
        }
        assertThat(attempt("ann", true)).contains("ann");
    }
}
