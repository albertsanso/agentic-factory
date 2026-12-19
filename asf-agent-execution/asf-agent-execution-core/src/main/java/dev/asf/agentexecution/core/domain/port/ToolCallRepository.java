package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.domain.model.ToolCall;
import dev.asf.platform.kernel.RunId;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Stores tool calls and, apart from them, the results that a repeated call is answered with. Events that a call
 * recorded are published in the transaction that stores it.
 */
public interface ToolCallRepository {

    /**
     * Does {@code work} in one transaction while no other transaction does so for this attempt, so that the
     * calls that {@code work} counts and looks up do not change under it.
     */
    <T> T inAttempt(RunId runId, int attempt, Supplier<T> work);

    Optional<ToolCall> findByCallId(RunId runId, int attempt, String callId);

    /** How many calls of the attempt are stored. */
    int countOfAttempt(RunId runId, int attempt);

    void insert(ToolCall call);

    Optional<ToolCall> find(UUID id);

    /**
     * Loads the call under a lock, and stores it if {@code change} returns true. What {@code change} stores
     * through this repository belongs to the same transaction.
     */
    void update(UUID id, Predicate<ToolCall> change);

    /** Does nothing if the call has a result already. */
    void storeResult(ToolCall call, String result);

    Optional<String> result(UUID id);

    void deleteResults(RunId runId, int attempt);

    /** Of the attempts whose run no longer runs, or runs a later one. */
    void deleteResultsOfEndedAttempts();

    /** Updates the allowed calls without an outcome of the attempts that have ended. */
    void updateUnfinishedOfEndedAttempts(Consumer<ToolCall> change);
}
