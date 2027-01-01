package dev.asf.changedelivery.core.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.changedelivery.core.BuildJudge;
import dev.asf.changedelivery.core.BuildJudge.Judgement;
import dev.asf.changedelivery.core.BuildJudge.Outcome;
import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.domain.event.BuildJudgedEvent;
import dev.asf.changedelivery.core.domain.event.BuildRepeatedEvent;
import dev.asf.changedelivery.core.domain.model.BuildState;
import dev.asf.changedelivery.core.domain.port.SourceHost.Build;
import dev.asf.changedelivery.core.domain.port.SourceHost.Check;
import dev.asf.changedelivery.core.domain.port.SourceHost.LogSize;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class BuildJudgeTest {

    private static final String GITHUB = "acme/demo";
    private static final DeliveryTarget RERUN = new DeliveryTarget(GITHUB, "main", List.of(), false, true);
    private static final DeliveryTarget NO_RERUN = new DeliveryTarget(GITHUB, "main");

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

    private final FakeHost host = new FakeHost();
    private final InMemoryBuildFailures failures = new InMemoryBuildFailures();
    private final TestClock clock = new TestClock();
    private final BuildJudge judge = new BuildJudge(host, failures, clock);

    private static Check check(String name, String conclusion, long suite) {
        var completed = conclusion != null;
        var failed = "failure".equals(conclusion) || "timed_out".equals(conclusion)
                || "action_required".equals(conclusion);
        return new Check(name, completed, failed, null, null, conclusion, suite, "https://ci/" + name);
    }

    private void build(int attempt, Check... checks) {
        host.checks = List.of(checks);
        host.buildsOf.put("c1", java.util.Arrays.stream(checks)
                .filter(check -> check.checkSuite() != 0)
                .map(check -> new Build(check.checkSuite() * 10, check.checkSuite(), attempt, check.completed()))
                .toList());
    }

    private Judgement judge(DeliveryTarget target) {
        return judge.judge(null, target, "c1", LogSize.FEEDBACK, false);
    }

    private BuildState stored() {
        return failures.find(GITHUB, "c1").orElseThrow().state();
    }

    @Test
    void aFailureThatPassesWhenRepeatedIsFlaky() {
        build(1, check("test", "failure", 7), check("lint", "success", 8));

        assertEquals(Outcome.REPEATING, judge(RERUN).outcome());
        assertEquals(List.of(70L), host.reruns);

        build(2, check("test", null, 7));
        assertEquals(Outcome.REPEATING, judge(RERUN).outcome());

        build(2, check("test", "success", 7), check("lint", "success", 8));
        assertEquals(Outcome.FLAKY, judge(RERUN).outcome());
        assertEquals(BuildState.FLAKY, stored());
        assertEquals(1, host.reruns.size());
        assertEquals(
                List.of(BuildRepeatedEvent.class, BuildJudgedEvent.class),
                failures.published.stream().map(Object::getClass).toList());
    }

    @Test
    void aFailureThatRepeatsIsBrokenAndNotRunAThirdTime() {
        build(1, check("test", "failure", 7));
        judge(RERUN);
        build(2, check("test", "failure", 7));

        var judged = judge(RERUN);

        assertEquals(Outcome.BROKEN, judged.outcome());
        assertTrue(judged.repeated());
        assertEquals(Outcome.BROKEN, judge(RERUN).outcome());
        assertEquals(1, host.reruns.size());
        assertEquals(2, failures.published.size());
    }

    @Test
    void aBuildThatAPersonRanAgainIsNotRepeated() {
        build(2, check("test", "failure", 7));

        var judged = judge(RERUN);

        assertEquals(Outcome.BROKEN, judged.outcome());
        assertTrue(judged.repeated());
        assertTrue(host.reruns.isEmpty());
    }

    @Test
    void whatCannotBeRunAgainIsBrokenAndNothingIsRepeated() {
        for (var other : List.of(check("ci/jenkins", "failure", 0), check("approval", "action_required", 9))) {
            failures.rows.clear();
            build(1, check("test", "failure", 7), other);

            var judged = judge(RERUN);

            assertEquals(Outcome.BROKEN, judged.outcome(), other.name());
            assertFalse(judged.repeated());
        }
        assertTrue(host.reruns.isEmpty());
    }

    @Test
    void aRepositoryThatDoesNotAllowItIsBrokenAtOnce() {
        build(1, check("test", "failure", 7));

        assertEquals(Outcome.BROKEN, judge(NO_RERUN).outcome());
        assertTrue(host.reruns.isEmpty());
    }

    @Test
    void aRefusalOfThePlatformLeavesTheBuildBroken() {
        host.rerunAllowed = false;
        build(1, check("test", "failure", 7));

        var judged = judge(RERUN);

        assertEquals(Outcome.BROKEN, judged.outcome());
        assertFalse(judged.repeated());
        assertEquals(BuildState.BROKEN, stored());
    }

    @Test
    void nothingIsJudgedWhileSomethingRuns() {
        build(1, check("test", "failure", 7), check("lint", null, 8));
        assertEquals(Outcome.RUNNING, judge(RERUN).outcome());

        // The job that depends on this one has no check yet, but the build goes on.
        build(1, check("test", "failure", 7));
        host.buildsOf.put("c1", List.of(new Build(70, 7, 1, false)));
        assertEquals(Outcome.RUNNING, judge(RERUN).outcome());
        assertTrue(host.reruns.isEmpty());
    }

    @Test
    void aJobThatFirstRunsInTheSecondAttemptAndFailsIsBroken() {
        build(1, check("build", "failure", 7));
        judge(RERUN);
        build(2, check("build", "success", 7), check("deploy", "failure", 7));
        host.buildsOf.put("c1", List.of(new Build(70, 7, 2, true)));

        assertEquals(Outcome.BROKEN, judge(RERUN).outcome());
        assertEquals(1, host.reruns.size());
    }

    @Test
    void afterACrashBeforeTheRequestTheBuildIsTakenForNotRepeatedLater() {
        build(1, check("test", "failure", 7));
        host.rerunFails = new IllegalStateException("the process stopped");
        assertThrows(IllegalStateException.class, () -> judge(RERUN));
        host.rerunFails = null;

        assertEquals(Outcome.REPEATING, judge(RERUN).outcome());
        clock.now = clock.now.plus(Duration.ofMinutes(10));
        var judged = judge(RERUN);

        assertEquals(Outcome.BROKEN, judged.outcome());
        assertFalse(judged.repeated());
        assertTrue(host.reruns.isEmpty());
    }

    @Test
    void cancelledAndEmptyBuildsAreUndecidedAndPassingOnesPassed() {
        build(1);
        assertEquals(Outcome.UNDECIDED, judge(RERUN).outcome());
        build(1, check("test", "cancelled", 7), check("lint", "success", 8));
        assertEquals(Outcome.UNDECIDED, judge(RERUN).outcome());
        build(1, check("test", "success", 7));
        assertEquals(Outcome.PASSED, judge(RERUN).outcome());
    }

    @Test
    void aBrokenBuildThatPassesLaterIsFlaky() {
        build(1, check("test", "failure", 7));
        judge(NO_RERUN);
        build(2, check("test", "success", 7));

        assertEquals(Outcome.FLAKY, judge(NO_RERUN).outcome());
        assertEquals(BuildState.FLAKY, stored());
    }

    @Test
    void onlyTheChecksThatCountAreJudged() {
        build(1, check("test", "success", 7), check("coverage", "failure", 8));

        assertEquals(Outcome.PASSED, judge(new DeliveryTarget(GITHUB, "main", List.of("test"))).outcome());
    }

    @Test
    void carriesTheNamedChecksThatItSawSoThatAMissingSkippedOrCancelledOneCanBeTold() {
        var named = new DeliveryTarget(GITHUB, "main", List.of("test", "lint", "deploy"), false, false);
        build(1, check("test", "skipped", 7), check("lint", "cancelled", 8), check("other", "success", 9));

        var judged = judge(named);

        assertEquals(List.of("test", "lint"), judged.checks().stream().map(Check::name).toList());
        assertEquals(List.of("skipped", "cancelled"), judged.checks().stream().map(Check::conclusion).toList());
        assertEquals(Outcome.UNDECIDED, judged.outcome());
    }
}
