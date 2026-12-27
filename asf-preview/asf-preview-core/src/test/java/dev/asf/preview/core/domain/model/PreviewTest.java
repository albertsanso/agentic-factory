package dev.asf.preview.core.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.preview.core.domain.event.PreviewEndedEvent;
import dev.asf.preview.core.domain.event.PreviewStartedEvent;
import dev.asf.preview.core.domain.event.PreviewVersionShownEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PreviewTest {

    private static final WorkItemId WORK = new WorkItemId(new UUID(0, 1));
    private static final PreviewVersion FIRST = PreviewVersion.ofChange("aaaa");
    private static final PreviewVersion SECOND = PreviewVersion.ofBranch("bbbb");
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final Preview preview =
            Preview.start(new UUID(0, 9), WORK, "demo", "ann", FIRST, NOW, Duration.ofHours(4));

    @Test
    void startsWithItsFirstGenerationAndItsEnd() {
        assertEquals(PreviewState.STARTING, preview.state());
        assertEquals(NOW.plus(Duration.ofHours(4)), preview.endsAt());
        assertEquals(1, preview.starting().orElseThrow().number());
        assertTrue(preview.answering().isEmpty());
        assertEquals(List.of(PreviewStartedEvent.class), events());
    }

    @Test
    void runsOnceReady() {
        preview.ready(1);
        preview.ready(1);

        assertEquals(PreviewState.RUNNING, preview.state());
        assertEquals(1, preview.answering().orElseThrow().number());
        assertTrue(preview.starting().isEmpty());
        assertEquals(List.of(PreviewStartedEvent.class, PreviewVersionShownEvent.class), events());
    }

    @Test
    void aNewVersionStartsWhileTheOldOneAnswersAndThenTakesOver() {
        preview.ready(1);
        preview.show(SECOND);
        preview.show(SECOND);

        assertEquals(1, preview.answering().orElseThrow().number());
        assertEquals(2, preview.starting().orElseThrow().number());
        assertTrue(preview.toRemove().isEmpty());

        preview.ready(2);

        assertEquals(2, preview.answering().orElseThrow().number());
        assertEquals(List.of(1), preview.toRemove().stream().map(Generation::number).toList());
        preview.removed(1);
        assertTrue(preview.toRemove().isEmpty());
        assertEquals(PreviewState.RUNNING, preview.state());
    }

    @Test
    void aNewerVersionSupersedesOneThatStillStarts() {
        preview.show(SECOND);

        assertEquals(2, preview.starting().orElseThrow().number());
        assertEquals(List.of(1), preview.toRemove().stream().map(Generation::number).toList());
        preview.ready(1);
        assertEquals(PreviewState.STARTING, preview.state());
    }

    @Test
    void aFailedStartEndsItAndKeepsTheReason() {
        preview.failed(1, "not ready", "output");

        assertEquals(PreviewState.FAILED, preview.state());
        assertEquals("not ready", preview.reason());
        assertEquals("output", preview.latest().output());
        assertEquals(1, preview.toRemove().size());
        preview.removed(1);
        assertEquals(PreviewState.FAILED, preview.state());
        assertEquals(List.of(PreviewStartedEvent.class, PreviewEndedEvent.class), events());
    }

    @Test
    void aNewVersionThatFailsTakesTheOldOneWithIt() {
        preview.ready(1);
        preview.show(SECOND);

        preview.failed(2, "not ready", null);

        assertEquals(PreviewState.FAILED, preview.state());
        assertTrue(preview.answering().isEmpty());
        assertEquals(2, preview.toRemove().size());
    }

    @Test
    void aLostSandboxFailsIt() {
        preview.ready(1);

        preview.failed(1, "gone", null);

        assertEquals(PreviewState.FAILED, preview.state());
    }

    @Test
    void aFailureOfAGenerationThatIsToBeRemovedIsIgnored() {
        preview.show(SECOND);

        preview.failed(1, "superseded", null);

        assertEquals(PreviewState.STARTING, preview.state());
    }

    @Test
    void endsOnceItsSandboxesAreRemoved() {
        preview.ready(1);

        preview.end("stopped", "ann");
        preview.end("again", null);

        assertEquals(PreviewState.ENDING, preview.state());
        assertEquals("stopped", preview.reason());
        preview.removed(1);
        assertEquals(PreviewState.ENDED, preview.state());
    }

    @Test
    void endsWhileItStarts() {
        preview.end("merged", null);
        preview.ready(1);

        assertEquals(PreviewState.ENDING, preview.state());
        preview.removed(1);
        assertEquals(PreviewState.ENDED, preview.state());
    }

    @Test
    void doesNothingMoreOnceItIsNotLive() {
        preview.failed(1, "x", null);

        preview.show(SECOND);
        preview.ready(1);
        preview.end("y", null);

        assertEquals(PreviewState.FAILED, preview.state());
        assertEquals("x", preview.reason());
        assertEquals(1, preview.generations().size());
    }

    @Test
    void derivesTheSandboxFromThePreviewAndTheGeneration() {
        assertEquals(Generation.sandboxOf(preview.id(), 1), Generation.sandboxOf(preview.id(), 1));
        assertTrue(!Generation.sandboxOf(preview.id(), 1).equals(Generation.sandboxOf(preview.id(), 2)));
    }

    private List<Class<?>> events() {
        return preview.getEvents().stream().<Class<?>>map(Object::getClass).toList();
    }
}
