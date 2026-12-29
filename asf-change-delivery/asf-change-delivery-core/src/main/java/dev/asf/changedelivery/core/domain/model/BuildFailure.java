package dev.asf.changedelivery.core.domain.model;

import dev.asf.changedelivery.core.domain.event.BuildJudgedEvent;
import dev.asf.changedelivery.core.domain.event.BuildRepeatedEvent;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: what the factory found about the failed build of one commit of one repository on GitHub. There is
 * one per repository and commit, so that a failure is repeated once.
 */
public class BuildFailure extends Entity {

    private final String github;
    private final String commit;
    private final List<FailedCheck> checks;
    private BuildState state;
    private boolean repeated;
    private final Instant foundAt;
    private Instant judgedAt;

    private BuildFailure(
            String github,
            String commit,
            List<FailedCheck> checks,
            BuildState state,
            boolean repeated,
            Instant foundAt,
            Instant judgedAt) {
        this.github = Objects.requireNonNull(github, "github must not be null");
        this.commit = Objects.requireNonNull(commit, "commit must not be null");
        this.checks = List.copyOf(checks);
        this.state = Objects.requireNonNull(state, "state must not be null");
        this.repeated = repeated;
        this.foundAt = Objects.requireNonNull(foundAt, "foundAt must not be null");
        this.judgedAt = judgedAt;
    }

    /** A failure whose failed jobs are about to be run again. */
    public static BuildFailure repeating(String github, String commit, List<FailedCheck> checks, Instant at) {
        var failure = new BuildFailure(github, commit, checks, BuildState.REPEATING, false, at, null);
        failure.publishEvent(BuildRepeatedEvent.of(github, commit, names(checks)));
        return failure;
    }

    /** A failure that is broken at once; {@code repeated} says that somebody else had run it again already. */
    public static BuildFailure broken(
            String github, String commit, List<FailedCheck> checks, boolean repeated, Instant at) {
        var failure = new BuildFailure(github, commit, checks, BuildState.BROKEN, repeated, at, at);
        failure.publishEvent(BuildJudgedEvent.of(github, commit, BuildState.BROKEN, repeated, names(checks)));
        return failure;
    }

    /** A failure loaded from storage: no events. */
    public static BuildFailure createExisting(
            String github,
            String commit,
            List<FailedCheck> checks,
            BuildState state,
            boolean repeated,
            Instant foundAt,
            Instant judgedAt) {
        return new BuildFailure(github, commit, checks, state, repeated, foundAt, judgedAt);
    }

    /** The build failed again, or could not be repeated. Returns whether this recorded something. */
    public boolean broke(boolean failedAgain, Instant at) {
        if (state != BuildState.REPEATING) {
            return false;
        }
        judge(BuildState.BROKEN, failedAgain, at);
        return true;
    }

    /** Every failed check passed for the same commit. Returns whether this recorded something. */
    public boolean passed(Instant at) {
        if (state == BuildState.FLAKY) {
            return false;
        }
        judge(BuildState.FLAKY, true, at);
        return true;
    }

    private void judge(BuildState judged, boolean wasRepeated, Instant at) {
        state = judged;
        repeated = wasRepeated;
        judgedAt = at;
        publishEvent(BuildJudgedEvent.of(github, commit, state, repeated, names(checks)));
    }

    private static List<String> names(List<FailedCheck> checks) {
        return checks.stream().map(FailedCheck::name).toList();
    }

    public String github() {
        return github;
    }

    public String commit() {
        return commit;
    }

    /** The checks that had failed when the failure was first seen. */
    public List<FailedCheck> checks() {
        return checks;
    }

    public BuildState state() {
        return state;
    }

    /** Whether the failed jobs ran a second time, by the factory or by a person. */
    public boolean repeated() {
        return repeated;
    }

    public Instant foundAt() {
        return foundAt;
    }

    /** Null while the build is repeated. */
    public Instant judgedAt() {
        return judgedAt;
    }
}
