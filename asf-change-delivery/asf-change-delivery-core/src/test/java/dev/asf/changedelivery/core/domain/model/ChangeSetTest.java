package dev.asf.changedelivery.core.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.changedelivery.core.domain.event.PullRequestMergedEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ChangeSetTest {

    private static final Instant NOW = Instant.parse("2026-01-02T03:04:05Z");

    private final ChangeSet open = ChangeSet.createExisting(
            new WorkItemId(new UUID(0, 1)), new RunId(new UUID(0, 2)), "demo", "base", "digest", "asf/x", "head", 1,
            "https://x/1", ChangeSetStatus.OPEN, null, NOW, Follow.NONE);

    @Test
    void oneFromBeforeKnowsNothingAboutMerging() {
        assertEquals(MergeState.NONE, open.merging());
    }

    @Test
    void aMergeByAPersonDropsWhatTheFactoryAskedFor() {
        open.asking(new MergeState.Grounds("head", 0, "1.0.0", List.of("test"), NOW));

        open.merged("m", "alice", NOW);

        var merged = (PullRequestMergedEvent) open.getEvents().iterator().next();
        assertFalse(merged.automatic());
        assertNull(merged.grounds());
        assertEquals(false, open.merging().automatic());
        assertNull(open.merging().outlook());
    }

    @Test
    void aMergeOfTheFactoryKeepsItsGrounds() {
        var grounds = new MergeState.Grounds("head", 0, "1.0.0", List.of("test"), NOW);
        assertTrue(open.asking(grounds));

        open.merged("m", "app[bot]", true, NOW);

        var merged = (PullRequestMergedEvent) open.getEvents().iterator().next();
        assertTrue(merged.automatic());
        assertEquals(grounds, merged.grounds());
        assertFalse(open.asking(grounds), "Nothing is asked for a merged one");
    }
}
