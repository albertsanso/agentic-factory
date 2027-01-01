package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.BuildFailure;
import dev.asf.changedelivery.core.domain.model.BuildState;
import dev.asf.changedelivery.core.domain.model.FailedCheck;
import dev.asf.changedelivery.core.domain.port.BuildFailureRepository;
import dev.asf.changedelivery.core.domain.port.Credential;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import dev.asf.changedelivery.core.domain.port.SourceHost.Build;
import dev.asf.changedelivery.core.domain.port.SourceHost.Check;
import dev.asf.changedelivery.core.domain.port.SourceHost.LogSize;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The one judgement of the build of a commit, for followed pull requests, watched branches and requests alike.
 * Only a repetition proves that a build is flaky.
 *
 * <p>The attempt number of the platform is what keeps a build from being run a third time: after a restart between
 * the request and its answer the build is at attempt 2 or still runs.
 */
public class BuildJudge {

    /** A build that is still at its first attempt this long after the request was not repeated. */
    static final Duration REPETITION_STARTS_WITHIN = Duration.ofMinutes(10);

    public enum Outcome {
        /** Something has not ended. */
        RUNNING,
        PASSED,
        /** Nothing ran, or something was cancelled and nothing failed. */
        UNDECIDED,
        REPEATING,
        FLAKY,
        BROKEN
    }

    /**
     * {@code failed} are the checks that fail now, with their logs; {@code repeated} says for a broken build
     * whether it failed again, and {@code checks} are all those that count and were seen.
     */
    public record Judgement(Outcome outcome, List<Check> failed, boolean repeated, List<Check> checks) {

        public Judgement(Outcome outcome, List<Check> failed, boolean repeated) {
            this(outcome, failed, repeated, List.of());
        }

        private Judgement seeing(List<Check> seen) {
            return new Judgement(outcome, failed, repeated, seen);
        }

        private static Judgement of(Outcome outcome) {
            return new Judgement(outcome, List.of(), false);
        }
    }

    private final SourceHost host;
    private final BuildFailureRepository failures;
    private final Clock clock;

    public BuildJudge(SourceHost host, BuildFailureRepository failures, Clock clock) {
        this.host = host;
        this.failures = failures;
        this.clock = clock;
    }

    /**
     * Judges the build of {@code commit}. With {@code wholeBuild} it is judged only when all its builds have ended,
     * as a job that depends on another one has no check before that one is done; a repository that repeats builds is
     * always judged so. Without it, the checks that exist decide.
     */
    public Judgement judge(
            Credential credential, DeliveryTarget target, String commit, LogSize log, boolean wholeBuild) {
        var github = target.github();
        var stored = failures.find(github, commit).orElse(null);
        var checks = host.checks(credential, github, commit, log).stream()
                .filter(check -> target.checks().isEmpty() || target.checks().contains(check.name()))
                .toList();
        return verdict(credential, target, commit, wholeBuild, stored, checks).seeing(checks);
    }

    private Judgement verdict(
            Credential credential,
            DeliveryTarget target,
            String commit,
            boolean wholeBuild,
            BuildFailure stored,
            List<Check> checks) {
        var github = target.github();
        List<Build> builds = wholeBuild || target.rerunBuilds()
                ? host.builds(credential, github, commit)
                : List.of();
        var repeating = stored != null && stored.state() == BuildState.REPEATING;
        if (!checks.stream().allMatch(Check::completed) || !builds.stream().allMatch(Build::completed)) {
            return Judgement.of(repeating ? Outcome.REPEATING : Outcome.RUNNING);
        }
        var failed = checks.stream().filter(Check::failed).toList();
        if (failed.isEmpty()) {
            return passed(stored, checks);
        }
        var bySuite = builds.stream()
                .filter(build -> build.checkSuite() != 0)
                .collect(Collectors.toMap(Build::checkSuite, build -> build, (first, _) -> first));
        if (stored == null) {
            return first(target, commit, failed, bySuite);
        }
        if (repeating) {
            return repeated(stored, failed, bySuite);
        }
        return new Judgement(Outcome.BROKEN, failed, stored.repeated() || secondAttempt(failed, bySuite));
    }

    private Judgement passed(BuildFailure stored, List<Check> checks) {
        if (checks.isEmpty() || checks.stream().anyMatch(Check::cancelled)) {
            return Judgement.of(Outcome.UNDECIDED);
        }
        if (stored == null) {
            return Judgement.of(Outcome.PASSED);
        }
        var present = checks.stream().map(Check::name).collect(Collectors.toSet());
        if (!stored.checks().stream().map(FailedCheck::name).allMatch(present::contains)) {
            return Judgement.of(Outcome.UNDECIDED);
        }
        failures.update(stored.github(), stored.commit(), failure -> failure.passed(clock.instant()));
        return Judgement.of(Outcome.FLAKY);
    }

    /** The first time that the failure of this commit is seen. */
    private Judgement first(DeliveryTarget target, String commit, List<Check> failed, Map<Long, Build> builds) {
        var github = target.github();
        var names = failed.stream().map(check -> new FailedCheck(check.name(), check.url())).toList();
        var repeatable = target.rerunBuilds() && failed.stream().allMatch(check -> {
            var build = builds.get(check.checkSuite());
            return build != null
                    && build.attempt() == 1
                    && ("failure".equals(check.conclusion()) || "timed_out".equals(check.conclusion()));
        });
        if (!repeatable) {
            var repeated = secondAttempt(failed, builds);
            failures.insert(BuildFailure.broken(github, commit, names, repeated, clock.instant()));
            return new Judgement(Outcome.BROKEN, failed, repeated);
        }
        // Stored first: of two looks at the same time only one asks.
        if (!failures.insert(BuildFailure.repeating(github, commit, names, clock.instant()))) {
            return Judgement.of(Outcome.REPEATING);
        }
        var runs = new LinkedHashSet<Long>();
        failed.forEach(check -> runs.add(builds.get(check.checkSuite()).id()));
        for (var run : runs) {
            if (!host.rerun(github, run)) {
                failures.update(github, commit, failure -> failure.broke(false, clock.instant()));
                return new Judgement(Outcome.BROKEN, failed, false);
            }
        }
        return Judgement.of(Outcome.REPEATING);
    }

    /** The build had been asked to run again. */
    private Judgement repeated(BuildFailure stored, List<Check> failed, Map<Long, Build> builds) {
        var notStarted = failed.stream().anyMatch(check -> {
            var build = builds.get(check.checkSuite());
            return build != null && build.attempt() == 1;
        });
        var now = clock.instant();
        if (notStarted && now.isBefore(stored.foundAt().plus(REPETITION_STARTS_WITHIN))) {
            return Judgement.of(Outcome.REPEATING);
        }
        var failedAgain = !notStarted;
        failures.update(stored.github(), stored.commit(), failure -> failure.broke(failedAgain, now));
        return new Judgement(Outcome.BROKEN, failed, failedAgain);
    }

    /** Whether every failed check comes from a build that had run before. */
    private static boolean secondAttempt(List<Check> failed, Map<Long, Build> builds) {
        return failed.stream().allMatch(check -> {
            var build = builds.get(check.checkSuite());
            return build != null && build.attempt() > 1;
        });
    }
}
