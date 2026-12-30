package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseContents;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.model.Statement;
import dev.asf.changedelivery.core.domain.event.ReleaseRequestedEvent;
import dev.asf.changedelivery.core.domain.model.ReleaseSubmission;
import dev.asf.changedelivery.core.domain.model.SignOff;
import dev.asf.platform.kernel.WorkflowRef;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReleaseTest {

    private static final Instant AT = Instant.parse("2026-12-01T10:00:00Z");
    private static final ReleaseRange API = ReleaseRange.unread("api", "acme/api", "aaa", null);

    private static Release prepared() {
        return Release.prepare("payments", 1, "1.0.0", List.of(API), "ann", AT);
    }

    private static List<ReleaseRange> found(String requested) {
        return List.of(API.again(requested).read("aaa", "bbb", new ReleaseContents(List.of(), List.of(), List.of())));
    }

    private static ReleaseSubmission submission() {
        return new ReleaseSubmission(
                "digest", new WorkflowRef("signed", "1.0.0"), List.of("release-manager"), false, false, "ann", AT,
                List.of());
    }

    private static SignOff approval(String person) {
        return new SignOff("release-manager", person, true, null, AT, null);
    }

    private static Release draft() {
        var release = prepared();
        release.read(found(null));
        return release;
    }

    private static Release in(ReleaseState state) {
        var release = draft();
        if (state == ReleaseState.DRAFT) {
            return release;
        }
        release.submit(submission());
        if (state == ReleaseState.IN_SIGN_OFF) {
            return release;
        }
        release.decide(approval("bea"));
        if (state == ReleaseState.RELEASED) {
            release.tagged("api", "v1.0.0");
        }
        if (state == ReleaseState.CANCELLED) {
            release.cancel(false, "ann");
        }
        return release;
    }

    private static long requests(Release release) {
        return release.getEvents().stream().filter(ReleaseRequestedEvent.class::isInstance).count();
    }

    @Test
    void refusesAVersionThatCannotBeATag() {
        for (var version : new String[] {null, "", "1 0", "1/0", "v:1"}) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> Release.prepare("payments", 1, version, List.of(API), "ann", AT));
        }
    }

    @Test
    void asksToBeReadOnceForEachSetOfCommits() {
        var release = prepared();

        assertEquals(1L, requests(release));
        assertFalse(release.readAgain(Map.of(), "ann"));
        assertFalse(release.submit(submission()));
        assertTrue(release.readAgain(Map.of("api", "ccc"), "ann"));
        assertEquals(2L, requests(release));
        // What was read for the commits from before comes too late.
        assertFalse(release.read(found(null)));
        assertTrue(release.read(found("ccc")));
        assertFalse(release.read(found("ccc")));
        assertTrue(release.submit(submission()));
    }

    @Test
    void takesEachTransitionOnceAndOnlyFromItsState() {
        for (var state : ReleaseState.values()) {
            assertEquals(state == ReleaseState.DRAFT, in(state).submit(submission()), "submit " + state);
            assertEquals(state == ReleaseState.IN_SIGN_OFF, in(state).takeBack("ann"), "back " + state);
            assertEquals(state == ReleaseState.SIGNED, in(state).tagged("api", "v1.0.0"), "tag " + state);
            var cancels = state.open() || state == ReleaseState.SIGNED;
            assertEquals(cancels, in(state).cancel(false, "ann"), "cancel " + state);
            assertEquals(state == ReleaseState.DRAFT, in(state).readAgain(Map.of(), "ann"), "read " + state);
        }
        var signed = in(ReleaseState.SIGNED);
        assertFalse(signed.cancel(true, "ann"));
        assertEquals(ReleaseState.SIGNED, signed.state());
    }

    @Test
    void takesStatementsOnlyInADraftAndEachOnce() {
        var statement = new Statement(UUID.randomUUID(), "ann", AT, "Checked by hand", List.of("criterion"));
        var release = draft();

        assertTrue(release.state(statement));
        assertFalse(release.state(statement));
        release.submit(submission());
        assertFalse(release.withdrawStatement(statement.id(), "ann"));
        release.takeBack("ann");
        assertTrue(release.withdrawStatement(statement.id(), "ann"));
        assertEquals(List.of(), release.statements());
        assertThrows(
                IllegalArgumentException.class,
                () -> new Statement(UUID.randomUUID(), "ann", AT, " ", List.of("criterion")));
    }
}
