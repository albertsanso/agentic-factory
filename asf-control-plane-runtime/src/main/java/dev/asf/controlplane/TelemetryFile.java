package dev.asf.controlplane;

import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.operations.core.domain.model.Signal;
import dev.asf.operations.core.domain.model.TelemetrySettings;
import dev.asf.operations.core.domain.model.Worse;
import dev.asf.operations.core.domain.port.TelemetryTargets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.springframework.boot.convert.DurationStyle;

/** What {@code asf.sandbox.repositories} says about telemetry; a mistake stops the start and names the setting. */
final class TelemetryFile {

    private static final Pattern KEY =
            Pattern.compile(
            "telemetry\\.(window|settle|signals(?:\\[(\\d{1,2})]|\\.(\\d{1,2}))\\.(name|query|worse|by|floor))");
    private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9-]{0,39}");
    private static final Pattern PERCENT = Pattern.compile("(\\d{1,5})%");

    private TelemetryFile() {}

    static TelemetryTargets targets(Map<String, Map<String, String>> repositories, DeliveryTargets delivery) {
        var found = new TreeMap<String, TelemetrySettings>();
        repositories.forEach((repository, settings) -> {
            var window = Duration.ofMinutes(30);
            var settle = Duration.ofMinutes(5);
            var signals = new TreeMap<Integer, Map<String, String>>();
            var named = false;
            for (var entry : new TreeMap<>(settings).entrySet()) {
                var key = entry.getKey();
                if (!key.equals("telemetry") && !key.startsWith("telemetry.")) {
                    continue;
                }
                named = true;
                var matched = KEY.matcher(key);
                if (!matched.matches()) {
                    throw wrong(repository, key, "is not known: telemetry has window, settle and signals, each "
                            + "signal with name, query, worse, by and floor");
                }
                // The binder names an entry of a list signals.0 or signals[0], by where it comes from.
                var index = matched.group(2) != null ? matched.group(2) : matched.group(3);
                if (index != null) {
                    signals.computeIfAbsent(Integer.valueOf(index), _ -> new TreeMap<>())
                            .put(matched.group(4), entry.getValue());
                } else if (key.endsWith("window")) {
                    window = duration(repository, key, entry.getValue(), Duration.ofMinutes(1), Duration.ofHours(6));
                } else {
                    settle = duration(repository, key, entry.getValue(), Duration.ZERO, Duration.ofHours(6));
                }
            }
            if (!named) {
                return;
            }
            if (delivery.find(repository).map(target -> target.production()).isEmpty()) {
                throw wrong(repository, "telemetry", "needs releases.production, as only deployments there are checked");
            }
            if (signals.isEmpty()) {
                throw wrong(repository, "telemetry.signals", "names no signal");
            }
            var read = new ArrayList<Signal>();
            signals.forEach((index, signal) -> read.add(signal(repository, "telemetry.signals[" + index + "].", signal)));
            if (read.stream().map(Signal::name).distinct().count() < read.size()) {
                throw wrong(repository, "telemetry.signals", "has two signals of one name");
            }
            found.put(repository, new TelemetrySettings(window, settle, read));
        });
        var all = Set.copyOf(repositories.keySet());
        return new TelemetryTargets() {
            @Override
            public Optional<TelemetrySettings> find(String repository) {
                return Optional.ofNullable(found.get(repository));
            }

            @Override
            public Set<String> repositories() {
                return all;
            }
        };
    }

    private static Signal signal(String repository, String prefix, Map<String, String> settings) {
        var name = settings.getOrDefault("name", "");
        if (!NAME.matcher(name).matches()) {
            throw wrong(repository, prefix + "name", "must have a-z, 0-9 and '-', at most 40 characters");
        }
        var query = settings.getOrDefault("query", "");
        if (query.isBlank() || query.length() > 2_000) {
            throw wrong(repository, prefix + "query", "must be a query of at most 2000 characters");
        }
        var worse = switch (settings.getOrDefault("worse", "")) {
            case "higher" -> Worse.HIGHER;
            case "lower" -> Worse.LOWER;
            default -> throw wrong(repository, prefix + "worse", "must be higher or lower");
        };
        var by = PERCENT.matcher(settings.getOrDefault("by", ""));
        if (!by.matches()) {
            throw wrong(repository, prefix + "by", "must be a percentage, such as 50%");
        }
        double floor;
        try {
            floor = Double.parseDouble(settings.getOrDefault("floor", "0"));
        } catch (NumberFormatException e) {
            throw wrong(repository, prefix + "floor", "must be a number");
        }
        return new Signal(name, query, worse, Integer.parseInt(by.group(1)) / 100.0, floor);
    }

    private static Duration duration(String repository, String key, String value, Duration least, Duration most) {
        Duration duration;
        try {
            duration = DurationStyle.detectAndParse(value);
        } catch (IllegalArgumentException e) {
            throw wrong(repository, key, "is no duration, such as 30m");
        }
        if (duration.compareTo(least) < 0 || duration.compareTo(most) > 0) {
            throw wrong(repository, key, "must be from %s to %s".formatted(least, most));
        }
        return duration;
    }

    private static IllegalStateException wrong(String repository, String key, String what) {
        return new IllegalStateException(
                "Repository '%s': asf.sandbox.repositories.%s.%s %s.".formatted(repository, repository, key, what));
    }
}
