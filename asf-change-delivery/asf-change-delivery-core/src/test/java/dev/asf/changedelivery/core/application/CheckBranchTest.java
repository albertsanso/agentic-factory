package dev.asf.changedelivery.core.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.changedelivery.core.BuildJudge;
import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.application.checkbranch.CheckBranchCommand;
import dev.asf.changedelivery.core.application.checkbranch.CheckBranchCommandHandler;
import dev.asf.changedelivery.core.domain.event.BaseBranchBrokenEvent;
import dev.asf.changedelivery.core.domain.model.WatchedBranch;
import dev.asf.changedelivery.core.domain.port.SourceHost.Check;
import dev.asf.changedelivery.core.domain.port.WatchedBranchRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CheckBranchTest {

    private static final class TestClock extends Clock {

        private Instant now = Instant.parse("2026-01-01T00:00:00Z");

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    private final Map<String, WatchedBranch> stored = new HashMap<>();
    private final List<BaseBranchBrokenEvent> broken = new ArrayList<>();
    private final FakeHost host = new FakeHost();
    private final InMemoryBuildFailures failures = new InMemoryBuildFailures();
    private final TestClock clock = new TestClock();
    private boolean watch = true;

    private final WatchedBranchRepository branches = new WatchedBranchRepository() {

        @Override
        public Optional<WatchedBranch> find(String repository) {
            return Optional.ofNullable(stored.get(repository)).map(b -> WatchedBranch.createExisting(
                    b.repository(), b.branch(), b.commit(), b.since(), b.lastPassed(), b.brokenSince()));
        }

        @Override
        public void save(WatchedBranch branch) {
            stored.put(branch.repository(), branch);
            branch.getEvents().forEach(event -> broken.add((BaseBranchBrokenEvent) event));
        }

        @Override
        public void exclusively(String repository, Runnable action) {
            action.run();
        }
    };

    private void look(String head) {
        host.branchHeads.put("main", head);
        new CheckBranchCommandHandler(
                        branches,
                        _ -> Optional.of(new DeliveryTarget("acme/demo", "main", List.of(), watch, false)),
                        host,
                        new BuildJudge(host, failures, clock),
                        clock)
                .handle(new CheckBranchCommand("demo"));
    }

    private void build(String commit, String conclusion) {
        host.checksOf.put(commit, List.of(new Check(
                "build", conclusion != null, "failure".equals(conclusion), null, null, conclusion, 0, null)));
    }

    @Test
    void oneBrokenPeriodIsReportedOnceAndTheNextOneAgain() {
        build("a", "failure");
        look("a");
        build("b", "failure");
        look("b");
        look("b");
        assertEquals(1, broken.size());
        assertEquals("a", broken.getFirst().commit());

        build("c", "success");
        look("c");
        look("c");
        build("d", "failure");
        look("d");
        look("d");

        assertEquals(2, broken.size());
        assertEquals("d", broken.getLast().commit());
        assertEquals("c", broken.getLast().lastPassed());
    }

    @Test
    void aBusyBranchFollowsOneCommitToItsEnd() {
        build("a", null);
        look("a");
        look("b");
        assertEquals("a", stored.get("demo").commit());

        build("a", "success");
        look("c");

        assertEquals("c", stored.get("demo").commit());
        assertEquals("a", stored.get("demo").lastPassed());
    }

    @Test
    void aBuildThatNeverEndsAndACancelledOneAreLeftForANewerHead() {
        build("a", null);
        look("a");
        clock.now = clock.now.plus(Duration.ofHours(6));
        look("b");
        assertEquals("b", stored.get("demo").commit());

        build("b", "cancelled");
        look("c");
        assertEquals("c", stored.get("demo").commit());
        assertTrue(broken.isEmpty());
    }

    @Test
    void aRepositoryThatIsNotWatchedIsNotLookedAt() {
        watch = false;
        build("a", "failure");

        look("a");

        assertTrue(stored.isEmpty() && broken.isEmpty());
    }
}
