package dev.asf.operations.core;

import dev.asf.operations.core.domain.model.CheckState;
import dev.asf.operations.core.domain.model.Signal;
import dev.asf.operations.core.domain.model.SignalResult;
import dev.asf.operations.core.domain.model.Worse;
import java.time.Duration;
import java.util.List;

/**
 * Whether a signal got worse: the medians of the two sides, so that a single spike says nothing. Pure. A side with less
 * than half of the samples that a minute apart would give is not compared.
 */
public final class Comparison {

    /** The distance between two samples. */
    public static final Duration STEP = Duration.ofMinutes(1);

    private Comparison() {}

    public static SignalResult of(Signal signal, Duration window, List<Double> before, List<Double> after) {
        var expected = window.dividedBy(STEP);
        var was = enough(before, expected) ? median(before) : null;
        var is = enough(after, expected) ? median(after) : null;
        if (was == null || is == null) {
            return new SignalResult(signal.name(), was, is, CheckState.UNKNOWN);
        }
        var worse = signal.worse() == Worse.HIGHER
                ? is >= signal.floor() && is > was + Math.abs(was) * signal.by()
                : was >= signal.floor() && is < was - Math.abs(was) * signal.by();
        return new SignalResult(signal.name(), was, is, worse ? CheckState.REGRESSED : CheckState.PASSED);
    }

    private static boolean enough(List<Double> samples, long expected) {
        return !samples.isEmpty() && samples.size() * 2L >= expected;
    }

    private static double median(List<Double> samples) {
        var sorted = samples.stream().sorted().toList();
        var middle = sorted.size() / 2;
        return sorted.size() % 2 == 1 ? sorted.get(middle) : (sorted.get(middle - 1) + sorted.get(middle)) / 2;
    }
}
