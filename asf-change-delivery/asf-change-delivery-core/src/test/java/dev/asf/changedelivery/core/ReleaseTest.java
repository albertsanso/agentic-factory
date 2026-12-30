package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseContents;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.model.Statement;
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
        release.submit();
        if (state == ReleaseState.IN_SIGN_OFF) {
            return release;
        }
        release.signed();
        if (state == ReleaseState.RELEASED) {
            release.released();
        }
        if (state == ReleaseState.CANCELLED) {
            release.cancel(false);
        }
        return release;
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

        assertEquals(1, release.getEvents().size());
        assertFalse(release.readAgain(Map.of()));
        assertFalse(release.submit());
        assertTrue(release.readAgain(Map.of("api", "ccc")));
        assertEquals(2, release.getEvents().size());
        // What was read for the commits from before comes too late.
        assertFalse(release.read(found(null)));
        assertTrue(release.read(found("ccc")));
        assertFalse(release.read(found("ccc")));
        assertTrue(release.submit());
    }

    @Test
    void takesEachTransitionOnceAndOnlyFromItsState() {
        for (var state : ReleaseState.values()) {
            assertEquals(state == ReleaseState.DRAFT, in(state).submit(), "submit " + state);
            assertEquals(state == ReleaseState.IN_SIGN_OFF, in(state).backToDraft(), "back " + state);
            assertEquals(state == ReleaseState.IN_SIGN_OFF, in(state).signed(), "sign " + state);
            assertEquals(state == ReleaseState.SIGNED, in(state).released(), "release " + state);
            var cancels = state.open() || state == ReleaseState.SIGNED;
            assertEquals(cancels, in(state).cancel(false), "cancel " + state);
            assertEquals(state == ReleaseState.DRAFT, in(state).readAgain(Map.of()), "read " + state);
        }
        var signed = in(ReleaseState.SIGNED);
        assertFalse(signed.cancel(true));
        assertEquals(ReleaseState.SIGNED, signed.state());
    }

    @Test
    void takesStatementsOnlyInADraftAndEachOnce() {
        var statement = new Statement(UUID.randomUUID(), "ann", AT, "Checked by hand", List.of("criterion"));
        var release = draft();

        assertTrue(release.state(statement));
        assertFalse(release.state(statement));
        release.submit();
        assertFalse(release.withdrawStatement(statement.id()));
        release.backToDraft();
        assertTrue(release.withdrawStatement(statement.id()));
        assertEquals(List.of(), release.statements());
        assertThrows(
                IllegalArgumentException.class,
                () -> new Statement(UUID.randomUUID(), "ann", AT, " ", List.of("criterion")));
    }
}
