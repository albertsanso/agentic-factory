package dev.asf.changedelivery.core.domain.model;

import dev.asf.changedelivery.core.domain.event.BaseBranchBrokenEvent;
import java.time.Instant;
import java.util.Objects;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: the base branch of one repository whose builds are watched. It follows one commit until that is
 * judged, and only then takes the head, or a branch with frequent merges would never be judged. {@code brokenSince}
 * is the commit that broke it, and stays until a commit passes.
 */
public class WatchedBranch extends Entity {

    private final String repository;
    private String branch;
    private String commit;
    private Instant since;
    private String lastPassed;
    private String brokenSince;

    private WatchedBranch(
            String repository, String branch, String commit, Instant since, String lastPassed, String brokenSince) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.branch = Objects.requireNonNull(branch, "branch must not be null");
        this.commit = commit;
        this.since = since;
        this.lastPassed = lastPassed;
        this.brokenSince = brokenSince;
    }

    public static WatchedBranch of(String repository, String branch) {
        return new WatchedBranch(repository, branch, null, null, null, null);
    }

    /** A branch loaded from storage: no events. */
    public static WatchedBranch createExisting(
            String repository, String branch, String commit, Instant since, String lastPassed, String brokenSince) {
        return new WatchedBranch(repository, branch, commit, since, lastPassed, brokenSince);
    }

    /** The configuration names another branch now: nothing that was known holds for it. */
    public void rename(String name) {
        if (!branch.equals(name)) {
            branch = Objects.requireNonNull(name, "name must not be null");
            commit = null;
            since = null;
            lastPassed = null;
            brokenSince = null;
        }
    }

    public void follow(String head, Instant at) {
        if (!head.equals(commit)) {
            commit = head;
            since = at;
        }
    }

    /** The followed commit passed, or its failure was flaky. */
    public void passed() {
        lastPassed = commit;
        brokenSince = null;
    }

    /** The followed commit is broken. Only the first one of a broken period is reported. */
    public void broken() {
        if (brokenSince == null) {
            brokenSince = commit;
            publishEvent(BaseBranchBrokenEvent.of(repository, branch, commit, lastPassed));
        }
    }

    public String repository() {
        return repository;
    }

    public String branch() {
        return branch;
    }

    /** The commit that is followed, or null before the first look. */
    public String commit() {
        return commit;
    }

    /** Since when it is followed. */
    public Instant since() {
        return since;
    }

    public String lastPassed() {
        return lastPassed;
    }

    public String brokenSince() {
        return brokenSince;
    }
}
