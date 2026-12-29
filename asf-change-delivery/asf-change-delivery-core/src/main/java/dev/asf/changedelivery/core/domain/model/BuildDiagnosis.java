package dev.asf.changedelivery.core.domain.model;

import dev.asf.changedelivery.core.domain.event.DeliveryFailedEvent;
import dev.asf.changedelivery.core.domain.event.DiagnosisPostedEvent;
import dev.asf.changedelivery.core.domain.event.DiagnosisPreparedEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Objects;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: the diagnosis of the failed build of one commit, one per work item. It is of a pull request of a
 * person, which has a number, or of the base branch of a repository, which has none: the factory started that one
 * itself.
 */
public class BuildDiagnosis extends Entity {

    private final WorkItemId workItemId;
    private final String repository;
    private final String github;
    private final Integer number;
    private final String url;
    private final String commit;
    private final String branch;
    private final String sinceCommit;
    private DiagnosisState state;
    private DiagnosedBuild build;
    private String commentUrl;
    private String reason;
    private final Instant createdAt;

    private BuildDiagnosis(
            WorkItemId workItemId,
            String repository,
            String github,
            Integer number,
            String url,
            String commit,
            String branch,
            String sinceCommit,
            DiagnosisState state,
            DiagnosedBuild build,
            String commentUrl,
            String reason,
            Instant createdAt) {
        this.workItemId = Objects.requireNonNull(workItemId, "workItemId must not be null");
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.github = Objects.requireNonNull(github, "github must not be null");
        this.number = number;
        this.url = url;
        this.commit = Objects.requireNonNull(commit, "commit must not be null");
        this.branch = branch;
        this.sinceCommit = sinceCommit;
        this.state = Objects.requireNonNull(state, "state must not be null");
        this.build = build;
        this.commentUrl = commentUrl;
        this.reason = reason;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
    }

    /** The diagnosis of the pull request {@code number}, for its head {@code commit}. */
    public static BuildDiagnosis ofPullRequest(
            WorkItemId workItemId,
            String repository,
            String github,
            int number,
            String url,
            String commit,
            Instant at) {
        return new BuildDiagnosis(
                workItemId, repository, github, number, url, commit, null, null, DiagnosisState.REQUESTED, null,
                null, null, at);
    }

    /** The diagnosis of a broken commit of {@code branch}; {@code sinceCommit} last passed, or is null. */
    public static BuildDiagnosis ofBranch(
            WorkItemId workItemId,
            String repository,
            String github,
            String branch,
            String commit,
            String sinceCommit,
            Instant at) {
        return new BuildDiagnosis(
                workItemId, repository, github, null, null, commit,
                Objects.requireNonNull(branch, "branch must not be null"), sinceCommit, DiagnosisState.REQUESTED,
                null, null, null, at);
    }

    /** A diagnosis loaded from storage: no events. */
    public static BuildDiagnosis createExisting(
            WorkItemId workItemId,
            String repository,
            String github,
            Integer number,
            String url,
            String commit,
            String branch,
            String sinceCommit,
            DiagnosisState state,
            DiagnosedBuild build,
            String commentUrl,
            String reason,
            Instant createdAt) {
        return new BuildDiagnosis(
                workItemId, repository, github, number, url, commit, branch, sinceCommit, state, build, commentUrl,
                reason, createdAt);
    }

    /** Whether the build still has to be looked at: also while it is repeated, and after a preparation that failed. */
    public boolean awaitsPreparation() {
        return build == null
                && (state == DiagnosisState.REQUESTED
                        || state == DiagnosisState.REPEATING
                        || state == DiagnosisState.FAILED);
    }

    public boolean repeating() {
        if (!awaitsPreparation() || state == DiagnosisState.REPEATING) {
            return false;
        }
        state = DiagnosisState.REPEATING;
        return true;
    }

    /** The agent can start. Returns false if nothing was to be prepared. */
    public boolean prepared(DiagnosedBuild found) {
        if (!awaitsPreparation()) {
            return false;
        }
        build = Objects.requireNonNull(found, "found must not be null");
        state = DiagnosisState.PREPARED;
        reason = null;
        publishEvent(DiagnosisPreparedEvent.of(workItemId));
        return true;
    }

    /** The preparation failed for good. The work item is blocked, and a retry prepares again. */
    public boolean preparationFailed(String why) {
        if (!awaitsPreparation()) {
            return false;
        }
        state = DiagnosisState.FAILED;
        reason = Objects.requireNonNull(why, "why must not be null");
        return true;
    }

    /** The comment on a flaky build, which needs no agent, is posted. */
    public boolean flakyPosted(String address, String author) {
        if (!awaitsPreparation()) {
            return false;
        }
        posted(null, address, true, author);
        return true;
    }

    /** The diagnosis is posted. Repeating it records nothing. */
    public boolean posted(RunId run, String address) {
        if (build == null || state != DiagnosisState.PREPARED && state != DiagnosisState.FAILED) {
            return false;
        }
        posted(run, address, false, build.author());
        return true;
    }

    private void posted(RunId run, String address, boolean flaky, String author) {
        state = DiagnosisState.POSTED;
        commentUrl = Objects.requireNonNull(address, "address must not be null");
        reason = null;
        publishEvent(DiagnosisPostedEvent.of(workItemId, run, repository, commit, address, number, flaky, author));
    }

    /** Posting cannot succeed by repeating it. */
    public boolean postingFailed(RunId run, String why) {
        if (build == null || state != DiagnosisState.PREPARED && state != DiagnosisState.FAILED) {
            return false;
        }
        state = DiagnosisState.FAILED;
        reason = Objects.requireNonNull(why, "why must not be null");
        publishEvent(DeliveryFailedEvent.of(workItemId, run, reason));
        return true;
    }

    /** The posting is recorded again, for an event that was lost or came twice. */
    public void republish(RunId run) {
        if (state == DiagnosisState.POSTED) {
            publishEvent(DiagnosisPostedEvent.of(
                    workItemId, run, repository, commit, commentUrl, number, build == null,
                    build == null ? null : build.author()));
        }
    }

    /** The work item ended before anything was posted. A posted comment stays. */
    public boolean withdraw() {
        if (state.ended()) {
            return false;
        }
        state = DiagnosisState.WITHDRAWN;
        return true;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    /** The name of the repository in the configuration. */
    public String repository() {
        return repository;
    }

    /** {@code owner/name} on the platform. */
    public String github() {
        return github;
    }

    /** Null for the diagnosis of a branch. */
    public Integer number() {
        return number;
    }

    /** The address of the pull request, or null. */
    public String url() {
        return url;
    }

    public String commit() {
        return commit;
    }

    /** Null for the diagnosis of a pull request. */
    public String branch() {
        return branch;
    }

    public String sinceCommit() {
        return sinceCommit;
    }

    public DiagnosisState state() {
        return state;
    }

    /** Null until prepared, and for a flaky build. */
    public DiagnosedBuild build() {
        return build;
    }

    public String commentUrl() {
        return commentUrl;
    }

    public String reason() {
        return reason;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
