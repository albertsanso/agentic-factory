package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.ToolCall;
import dev.asf.agentexecution.core.domain.port.ToolCallRepository;
import dev.asf.platform.kernel.RunId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Calls in memory; what is deleted or swept is only written down. */
public class FakeToolCalls implements ToolCallRepository {

    public final List<ToolCall> stored = new ArrayList<>();
    public final Map<UUID, String> results = new HashMap<>();
    public final List<String> deleted = new ArrayList<>();

    @Override
    public <T> T inAttempt(RunId runId, int attempt, Supplier<T> work) {
        return work.get();
    }

    @Override
    public Optional<ToolCall> findByCallId(RunId runId, int attempt, String callId) {
        return stored.stream()
                .filter(call -> call.runId().equals(runId) && call.attempt() == attempt)
                .filter(call -> Objects.equals(call.callId(), callId))
                .findFirst();
    }

    @Override
    public int countOfAttempt(RunId runId, int attempt) {
        return (int) stored.stream()
                .filter(call -> call.runId().equals(runId) && call.attempt() == attempt)
                .count();
    }

    @Override
    public void insert(ToolCall call) {
        stored.add(call);
    }

    @Override
    public Optional<ToolCall> find(UUID id) {
        return stored.stream().filter(call -> call.id().equals(id)).findFirst();
    }

    @Override
    public void update(UUID id, Predicate<ToolCall> change) {
        find(id).ifPresent(change::test);
    }

    @Override
    public void storeResult(ToolCall call, String result) {
        results.putIfAbsent(call.id(), result);
    }

    @Override
    public Optional<String> result(UUID id) {
        return Optional.ofNullable(results.get(id));
    }

    @Override
    public void deleteResults(RunId runId, int attempt) {
        deleted.add(runId.value() + "/" + attempt);
        stored.stream()
                .filter(call -> call.runId().equals(runId) && call.attempt() == attempt)
                .forEach(call -> results.remove(call.id()));
    }

    @Override
    public void deleteResultsOfEndedAttempts() {
        deleted.add("ended");
    }

    @Override
    public void updateUnfinishedOfEndedAttempts(Consumer<ToolCall> change) {
        stored.forEach(change);
    }
}
