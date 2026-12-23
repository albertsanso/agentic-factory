package dev.asf.quality.core.domain.port;

import dev.asf.quality.core.domain.model.Evaluation;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Stores evaluations, and publishes the events that they recorded in the same transaction. */
public interface EvaluationRepository {

    void add(Evaluation evaluation);

    Optional<Evaluation> find(UUID id);

    /** The evaluations of a role, oldest first. */
    List<Evaluation> ofRole(String role);

    /** Every evaluation, oldest first. */
    List<Evaluation> all();

    /** Those that run, oldest first. */
    List<Evaluation> running();

    /** The evaluation that has a trial whose current run this is. */
    Optional<UUID> findByRun(UUID run);

    /** Locks the evaluation, applies the change and stores it if the change returns true. Returns that answer. */
    boolean update(UUID id, Predicate<Evaluation> change);

    /** Runs the action in one transaction, alone among those for the role. */
    <T> T exclusively(String role, Supplier<T> action);
}
