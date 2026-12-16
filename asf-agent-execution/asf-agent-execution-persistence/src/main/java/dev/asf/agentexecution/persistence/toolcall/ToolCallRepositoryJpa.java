package dev.asf.agentexecution.persistence.toolcall;

import dev.asf.agentexecution.api.ToolInvoked;
import dev.asf.agentexecution.core.domain.event.ToolInvokedEvent;
import dev.asf.agentexecution.core.domain.model.ContentDigest;
import dev.asf.agentexecution.core.domain.model.ToolCall;
import dev.asf.agentexecution.core.domain.port.ToolCallRepository;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.messaging.Outbox;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.albertsanso.commons.event.Event;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class ToolCallRepositoryJpa implements ToolCallRepository {

    private final ToolCallRepositoryHelper helper;
    private final Outbox outbox;

    ToolCallRepositoryJpa(ToolCallRepositoryHelper helper, Outbox outbox) {
        this.helper = helper;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public <T> T inAttempt(RunId runId, int attempt, Supplier<T> work) {
        helper.lock("tool-call:" + runId.value() + ":" + attempt);
        return work.get();
    }

    @Override
    public Optional<ToolCall> findByCallId(RunId runId, int attempt, String callId) {
        return helper.findByRunIdAndAttemptAndCallId(runId.value(), attempt, callId)
                .map(ToolCallRepositoryJpa::toDomain);
    }

    @Override
    public int countOfAttempt(RunId runId, int attempt) {
        return helper.countByRunIdAndAttempt(runId.value(), attempt);
    }

    @Override
    @Transactional
    public void insert(ToolCall call) {
        save(call);
    }

    @Override
    public Optional<ToolCall> find(UUID id) {
        return helper.findById(id).map(ToolCallRepositoryJpa::toDomain);
    }

    @Override
    @Transactional
    public void update(UUID id, Predicate<ToolCall> change) {
        helper.findByIdForUpdate(id)
                .map(ToolCallRepositoryJpa::toDomain)
                .filter(change)
                .ifPresent(this::save);
    }

    @Override
    @Transactional
    public void storeResult(ToolCall call, String result) {
        helper.insertResult(call.id(), result.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public Optional<String> result(UUID id) {
        return helper.findResult(id).map(content -> new String(content, StandardCharsets.UTF_8));
    }

    @Override
    @Transactional
    public void deleteResults(RunId runId, int attempt) {
        helper.deleteResults(runId.value(), attempt);
    }

    @Override
    @Transactional
    public void deleteResultsOfEndedAttempts() {
        helper.deleteResultsOfEndedAttempts();
    }

    @Override
    @Transactional
    public void updateUnfinishedOfEndedAttempts(Consumer<ToolCall> change) {
        helper.findUnfinishedOfEndedAttemptsForUpdate().stream()
                .map(ToolCallRepositoryJpa::toDomain)
                .forEach(change.andThen(this::save));
    }

    private void save(ToolCall call) {
        helper.save(toJpa(call));
        call.getEvents().stream().map(ToolCallRepositoryJpa::published).forEach(outbox::append);
    }

    private static ToolCallJPA toJpa(ToolCall call) {
        var row = new ToolCallJPA();
        row.id = call.id();
        row.runId = call.runId().value();
        row.attempt = call.attempt();
        row.callId = call.callId();
        row.tool = call.tool();
        row.admittedAt = call.admittedAt();
        row.decision = call.decision();
        row.reason = call.reason();
        row.argumentsSize = call.arguments().size();
        row.argumentsSha256 = call.arguments().sha256();
        row.outcome = call.outcome();
        row.durationMs = millis(call.duration());
        row.resultSize = call.result() == null ? null : call.result().size();
        row.resultSha256 = call.result() == null ? null : call.result().sha256();
        return row;
    }

    private static ToolCall toDomain(ToolCallJPA row) {
        return ToolCall.createExisting(
                row.id,
                new RunId(row.runId),
                row.attempt,
                row.callId,
                row.tool,
                row.admittedAt,
                row.decision,
                row.reason,
                new ContentDigest(row.argumentsSize, row.argumentsSha256),
                row.outcome,
                row.durationMs == null ? null : Duration.ofMillis(row.durationMs),
                row.resultSize == null ? null : new ContentDigest(row.resultSize, row.resultSha256));
    }

    private static Long millis(Duration duration) {
        return duration == null ? null : duration.toMillis();
    }

    /** What other contexts see. The outbox stores these records, so their shape and name must stay stable. */
    private static DomainEvent published(Event event) {
        return switch (event) {
            case ToolInvokedEvent e -> new ToolInvoked(
                    e.toolCallId(),
                    e.runId(),
                    e.attempt(),
                    e.callId(),
                    e.tool(),
                    e.admittedAt(),
                    ToolInvoked.Decision.valueOf(e.decision().name()),
                    e.reason(),
                    e.arguments().size(),
                    e.arguments().sha256(),
                    e.outcome() == null ? null : ToolInvoked.Outcome.valueOf(e.outcome().name()),
                    millis(e.duration()),
                    e.result() == null ? null : e.result().size(),
                    e.result() == null ? null : e.result().sha256());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }
}
