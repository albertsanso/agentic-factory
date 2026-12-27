package dev.asf.preview.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.preview.core.domain.event.PreviewEndedEvent;
import dev.asf.preview.core.domain.event.PreviewStartedEvent;
import dev.asf.preview.core.domain.event.PreviewVersionShownEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: the running instance of the change of a work item. Each version is a {@link Generation}: a new one
 * starts while the old one still answers, and takes over once it is ready. A preview that failed or ended keeps its
 * reason, and its sandboxes are removed.
 */
public class Preview extends Entity {

    private final UUID id;
    private final WorkItemId workItemId;
    private final String repository;
    private final String startedBy;
    private final Instant startedAt;
    private final Instant endsAt;
    private final List<Generation> generations;
    private PreviewState state;
    private String reason;

    private Preview(
            UUID id,
            WorkItemId workItemId,
            String repository,
            String startedBy,
            Instant startedAt,
            Instant endsAt,
            PreviewState state,
            String reason,
            List<Generation> generations) {
        this.id = Objects.requireNonNull(id);
        this.workItemId = Objects.requireNonNull(workItemId);
        this.repository = Objects.requireNonNull(repository);
        this.startedBy = Objects.requireNonNull(startedBy);
        this.startedAt = Objects.requireNonNull(startedAt);
        this.endsAt = Objects.requireNonNull(endsAt);
        this.state = Objects.requireNonNull(state);
        this.reason = reason;
        this.generations = new ArrayList<>(generations);
    }

    public static Preview start(
            UUID id,
            WorkItemId workItemId,
            String repository,
            String startedBy,
            PreviewVersion version,
            Instant now,
            Duration lifetime) {
        var preview = new Preview(
                id, workItemId, repository, startedBy, now, now.plus(lifetime), PreviewState.STARTING, null,
                List.of(new Generation(1, version, false, false, false, null)));
        preview.publishEvent(PreviewStartedEvent.of(workItemId, startedBy));
        return preview;
    }

    /** One loaded from storage: no events. */
    public static Preview createExisting(
            UUID id,
            WorkItemId workItemId,
            String repository,
            String startedBy,
            Instant startedAt,
            Instant endsAt,
            PreviewState state,
            String reason,
            List<Generation> generations) {
        return new Preview(
                id, workItemId, repository, startedBy, startedAt, endsAt, state, reason, generations);
    }

    /** A version to show from now on. Nothing happens if it is the newest one already, or the preview is not live. */
    public void show(PreviewVersion version) {
        if (!state.isLive() || latest().version().equals(version)) {
            return;
        }
        // One that is still starting is superseded; the one that answers stays until the new one is ready.
        replace(generation -> generation.ready() ? generation : generation.toRemove());
        generations.add(new Generation(latest().number() + 1, version, false, false, false, null));
    }

    /** The application of the generation answers. Ignored unless it is the one that the preview waits for. */
    public void ready(int number) {
        if (!state.isLive() || latest().number() != number || latest().ready()) {
            return;
        }
        replace(generation -> generation.number() == number ? generation.withReady() : generation.toRemove());
        state = PreviewState.RUNNING;
        publishEvent(PreviewVersionShownEvent.of(workItemId, number, latest().version().label()));
    }

    /**
     * The generation did not start, or its sandbox is gone. The preview has failed, also if an older version still
     * answered: showing that to somebody who approves a new one is worse than showing none. Ignored for a generation
     * that is to be removed anyway.
     */
    public void failed(int number, String why, String output) {
        var generation = generation(number).orElse(null);
        if (!state.isLive() || generation == null || generation.removal()) {
            return;
        }
        replace(other -> (other.number() == number ? other.withOutput(output) : other).toRemove());
        state = PreviewState.FAILED;
        reason = why;
        publishEvent(PreviewEndedEvent.of(workItemId, why, null));
    }

    /** Stops it: somebody asked, the work ended or the time is over. {@code by} is the person, or null. */
    public void end(String why, String by) {
        if (!state.isLive()) {
            return;
        }
        replace(Generation::toRemove);
        state = PreviewState.ENDING;
        reason = why;
        publishEvent(PreviewEndedEvent.of(workItemId, why, by));
        endedIfRemoved();
    }

    /** The sandbox of the generation is gone. */
    public void removed(int number) {
        replace(generation -> generation.number() == number && generation.removal()
                ? generation.withRemoved()
                : generation);
        endedIfRemoved();
    }

    private void endedIfRemoved() {
        if (state == PreviewState.ENDING && generations.stream().allMatch(Generation::removed)) {
            state = PreviewState.ENDED;
        }
    }

    private void replace(UnaryOperator<Generation> change) {
        generations.replaceAll(change);
    }

    public Generation latest() {
        return generations.getLast();
    }

    public Optional<Generation> generation(int number) {
        return generations.stream().filter(g -> g.number() == number).findFirst();
    }

    /** The generation that answers requests, if any. */
    public Optional<Generation> answering() {
        return state.isLive()
                ? generations.stream().filter(g -> g.ready() && !g.removal()).findFirst()
                : Optional.empty();
    }

    /** The generation that is to be started, if any. */
    public Optional<Generation> starting() {
        return state.isLive() && !latest().ready() && !latest().removal()
                ? Optional.of(latest())
                : Optional.empty();
    }

    /** Those whose sandbox is to be removed and is not yet. */
    public List<Generation> toRemove() {
        return generations.stream().filter(g -> g.removal() && !g.removed()).toList();
    }

    public UUID id() {
        return id;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String repository() {
        return repository;
    }

    public String startedBy() {
        return startedBy;
    }

    public Instant startedAt() {
        return startedAt;
    }

    public Instant endsAt() {
        return endsAt;
    }

    public PreviewState state() {
        return state;
    }

    public String reason() {
        return reason;
    }

    public List<Generation> generations() {
        return List.copyOf(generations);
    }
}
