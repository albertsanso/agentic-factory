package dev.asf.quality.core;

import dev.asf.quality.core.domain.model.Evaluation;
import dev.asf.quality.core.domain.model.Suite;
import dev.asf.quality.core.domain.model.SuiteTask;
import dev.asf.quality.core.domain.port.EvaluationRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

public final class EvaluationFixtures {

    public static final Instant NOW = Instant.parse("2027-01-01T00:00:00Z");

    private EvaluationFixtures() {}

    public static SuiteTask task(String name, String injection) {
        return new SuiteTask(
                name, "golden", "a".repeat(40), "Do " + name, List.of("java", "HiddenTest.java"), injection,
                Map.of("HiddenTest.java", "class HiddenTest {}".getBytes()));
    }

    public static Suite suite(String name, String version, int runs, int margin, SuiteTask... tasks) {
        return new Suite("coder", name, version, runs, margin, List.of(tasks), "hash");
    }

    public static Evaluation evaluation(String version, String limit, Suite... suites) {
        return Evaluation.createNew("coder", version, List.of(suites), new BigDecimal(limit), "ann", NOW);
    }

    /** Stores evaluations in memory; changes apply to the stored object. */
    public static class InMemory implements EvaluationRepository {

        public final Map<UUID, Evaluation> evaluations = new LinkedHashMap<>();

        @Override
        public void add(Evaluation evaluation) {
            evaluations.put(evaluation.id(), evaluation);
        }

        @Override
        public Optional<Evaluation> find(UUID id) {
            return Optional.ofNullable(evaluations.get(id));
        }

        @Override
        public List<Evaluation> ofRole(String role) {
            return evaluations.values().stream().filter(e -> e.role().equals(role)).toList();
        }

        @Override
        public List<Evaluation> all() {
            return new ArrayList<>(evaluations.values());
        }

        @Override
        public List<Evaluation> running() {
            return evaluations.values().stream()
                    .filter(e -> e.status() == dev.asf.quality.core.domain.model.EvaluationStatus.RUNNING)
                    .toList();
        }

        @Override
        public Optional<UUID> findByRun(UUID run) {
            return evaluations.values().stream()
                    .filter(e -> e.trials().stream().anyMatch(t -> t.run().equals(run)))
                    .map(Evaluation::id)
                    .findFirst();
        }

        @Override
        public boolean update(UUID id, Predicate<Evaluation> change) {
            return change.test(evaluations.get(id));
        }

        @Override
        public <T> T exclusively(String role, Supplier<T> action) {
            return action.get();
        }
    }
}
