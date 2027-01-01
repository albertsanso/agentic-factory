package dev.asf.operations.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.asf.operations.core.application.evaluatecheck.EvaluateCheckCommand;
import dev.asf.operations.core.application.evaluatecheck.EvaluateCheckCommandHandler;
import dev.asf.operations.core.application.opencheck.OpenCheckCommand;
import dev.asf.operations.core.application.opencheck.OpenCheckCommandHandler;
import dev.asf.operations.core.domain.model.CheckState;
import dev.asf.operations.core.domain.model.DeploymentCheck;
import dev.asf.operations.core.domain.model.Signal;
import dev.asf.operations.core.domain.model.TelemetrySettings;
import dev.asf.operations.core.domain.model.Worse;
import dev.asf.operations.core.domain.port.DeploymentCheckRepository;
import dev.asf.operations.core.domain.port.Telemetry;
import dev.asf.operations.core.domain.port.TelemetryTargets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class DeploymentCheckTest {

    private static final Instant DEPLOYED = Instant.parse("2026-12-01T10:00:00Z");
    private static final Duration WINDOW = Duration.ofMinutes(10);

    private final Map<UUID, DeploymentCheck> rows = new LinkedHashMap<>();
    private final List<Object> published = new ArrayList<>();
    private Instant now = DEPLOYED.plus(Duration.ofMinutes(15));
    private Function<Instant, List<Double>> measured = from -> flat(10, from.isBefore(DEPLOYED) ? 1.0 : 1.0);
    private final Signal errors = new Signal("errors", "q", Worse.HIGHER, 0.5, 0.1);
    private boolean named = true;

    private final TelemetryTargets targets = new TelemetryTargets() {
        @Override
        public Optional<TelemetrySettings> find(String repository) {
            return named && repository.equals("shop")
                    ? Optional.of(new TelemetrySettings(WINDOW, Duration.ofMinutes(5), List.of(errors)))
                    : Optional.empty();
        }

        @Override
        public Set<String> repositories() {
            return Set.of("shop");
        }
    };

    private final DeploymentCheckRepository checks = new DeploymentCheckRepository() {
        @Override
        public boolean add(DeploymentCheck check) {
            return rows.putIfAbsent(check.id(), check) == null;
        }

        @Override
        public boolean decide(DeploymentCheck check) {
            published.addAll(check.getEvents());
            return true;
        }

        @Override
        public Optional<DeploymentCheck> find(UUID id) {
            return Optional.ofNullable(rows.get(id));
        }

        @Override
        public List<UUID> pending() {
            return rows.values().stream()
                    .filter(check -> check.state() == CheckState.PENDING)
                    .map(DeploymentCheck::id)
                    .toList();
        }

        @Override
        public boolean deployedBetween(String repository, Instant after, Instant until) {
            return rows.values().stream().anyMatch(check -> check.repository().equals(repository)
                    && check.deployedAt().isAfter(after) && !check.deployedAt().isAfter(until));
        }

        @Override
        public List<DeploymentCheck> latest(Collection<String> repositories, int limit) {
            return List.copyOf(rows.values());
        }
    };

    private static List<Double> flat(int count, double value) {
        return Collections.nCopies(count, value);
    }

    private UUID open(String repository, Instant at) {
        var id = UUID.randomUUID();
        new OpenCheckCommandHandler(checks, targets, Clock.fixed(now, ZoneOffset.UTC))
                .handle(new OpenCheckCommand(id, repository, "c".repeat(40), at));
        return id;
    }

    private DeploymentCheck evaluate(UUID id) {
        Telemetry telemetry = (_, from, _) -> measured.apply(from);
        new EvaluateCheckCommandHandler(checks, targets, telemetry, Clock.fixed(now, ZoneOffset.UTC))
                .handle(new EvaluateCheckCommand(id));
        return rows.get(id);
    }

    @Test
    void anErrorRateThatRisesIsARegression() {
        measured = from -> flat(10, from.isBefore(DEPLOYED) ? 1.0 : 2.0);

        var check = evaluate(open("shop", DEPLOYED));

        assertEquals(CheckState.REGRESSED, check.state());
        assertEquals(1.0, check.signals().getFirst().before());
        assertEquals(2.0, check.signals().getFirst().after());
        assertEquals(1, published.size());
    }

    @Test
    void aRiseWithinTheLimitPasses() {
        measured = from -> flat(10, from.isBefore(DEPLOYED) ? 1.0 : 1.5);

        assertEquals(CheckState.PASSED, evaluate(open("shop", DEPLOYED)).state());
        assertEquals(List.of(), published);
    }

    @Test
    void valuesBelowTheFloorNeverCount() {
        measured = from -> flat(10, from.isBefore(DEPLOYED) ? 0.0 : 0.05);

        assertEquals(CheckState.PASSED, evaluate(open("shop", DEPLOYED)).state());
    }

    @Test
    void aSignalThatGetsWorseWhenItFalls() {
        var signal = new Signal("orders", "q", Worse.LOWER, 0.5, 1);

        assertEquals(CheckState.REGRESSED, Comparison.of(signal, WINDOW, flat(10, 10), flat(10, 4)).state());
        assertEquals(CheckState.PASSED, Comparison.of(signal, WINDOW, flat(10, 10), flat(10, 5)).state());
        assertEquals(CheckState.PASSED, Comparison.of(signal, WINDOW, flat(10, 0.5), flat(10, 0)).state());
    }

    @Test
    void tooFewSamplesAreUnknownAndNeverPassed() {
        measured = from -> flat(from.isBefore(DEPLOYED) ? 10 : 4, 1.0);

        assertEquals(CheckState.UNKNOWN, evaluate(open("shop", DEPLOYED)).state());
    }

    @Test
    void aCheckWaitsUntilItsTime() {
        now = DEPLOYED.plus(Duration.ofMinutes(14));

        assertEquals(CheckState.PENDING, evaluate(open("shop", DEPLOYED)).state());
    }

    @Test
    void aServerThatCannotBeReadIsTriedAgainForAnHour() {
        measured = _ -> {
            throw new TelemetryUnavailable("The telemetry server could not be read", null);
        };
        var id = open("shop", DEPLOYED);

        assertEquals(CheckState.PENDING, evaluate(id).state());
        now = DEPLOYED.plus(Duration.ofMinutes(76));
        var check = evaluate(id);

        assertEquals(CheckState.UNKNOWN, check.state());
        assertEquals("The telemetry server could not be read", check.reason());
    }

    @Test
    void aSecondDeploymentWithinTheWindowSupersedesTheFirst() {
        var first = open("shop", DEPLOYED);
        var second = open("shop", DEPLOYED.plus(Duration.ofMinutes(5)));
        now = DEPLOYED.plus(Duration.ofHours(1));

        assertEquals(CheckState.SUPERSEDED, evaluate(first).state());
        assertEquals(CheckState.PASSED, evaluate(second).state());
    }

    @Test
    void oldDeploymentsAndRepositoriesWithoutSignalsAreNotChecked() {
        open("shop", now.minus(Duration.ofHours(25)));
        open("docs", DEPLOYED);

        assertEquals(Map.of(), rows);
    }
}
