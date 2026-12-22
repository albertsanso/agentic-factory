package dev.asf.changedelivery.core.domain.model;

import dev.asf.changedelivery.core.domain.event.DeliveryFailedEvent;
import dev.asf.changedelivery.core.domain.event.PullRequestImportedEvent;
import dev.asf.changedelivery.core.domain.event.ReviewPostedEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: the review of one pull request that people wrote, one per work item. {@code earlier} holds what
 * the previous posted review of the pull request left open; {@code findings} is what this one comes to.
 */
public class PullRequestReview extends Entity {

    private final WorkItemId workItemId;
    private final String repository;
    private final String github;
    private final int number;
    private final String url;
    private ReviewState state;
    private ImportedPullRequest imported;
    private String reviewUrl;
    private String reason;
    private final Instant createdAt;
    private final int firstFindingId;
    private final List<ReviewFinding> earlier;
    private List<ReviewFinding> findings;

    private PullRequestReview(
            WorkItemId workItemId,
            String repository,
            String github,
            int number,
            String url,
            ReviewState state,
            ImportedPullRequest imported,
            String reviewUrl,
            String reason,
            Instant createdAt,
            int firstFindingId,
            List<ReviewFinding> earlier,
            List<ReviewFinding> findings) {
        this.workItemId = Objects.requireNonNull(workItemId, "workItemId must not be null");
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.github = Objects.requireNonNull(github, "github must not be null");
        this.number = number;
        this.url = Objects.requireNonNull(url, "url must not be null");
        this.state = Objects.requireNonNull(state, "state must not be null");
        this.imported = imported;
        this.reviewUrl = reviewUrl;
        this.reason = reason;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
        this.firstFindingId = firstFindingId;
        this.earlier = List.copyOf(earlier);
        this.findings = List.copyOf(findings);
    }

    /**
     * A requested review. {@code previous} is the last posted review of the same pull request, or null: what it
     * left open is what this one checks, and new findings are numbered after its last.
     */
    public static PullRequestReview request(
            WorkItemId workItemId,
            String repository,
            String github,
            int number,
            String url,
            PullRequestReview previous,
            Instant createdAt) {
        var earlier = previous == null
                ? List.<ReviewFinding>of()
                : previous.findings.stream()
                        .filter(finding -> finding.state() != FindingState.FIXED)
                        .map(finding -> finding.withState(FindingState.OPEN))
                        .toList();
        return new PullRequestReview(
                workItemId, repository, github, number, url, ReviewState.REQUESTED, null, null, null, createdAt,
                previous == null ? 1 : previous.nextFindingId(), earlier, List.of());
    }

    /** A review loaded from storage: no events. */
    public static PullRequestReview createExisting(
            WorkItemId workItemId,
            String repository,
            String github,
            int number,
            String url,
            ReviewState state,
            ImportedPullRequest imported,
            String reviewUrl,
            String reason,
            Instant createdAt,
            int firstFindingId,
            List<ReviewFinding> earlier,
            List<ReviewFinding> findings) {
        return new PullRequestReview(
                workItemId, repository, github, number, url, state, imported, reviewUrl, reason, createdAt,
                firstFindingId, earlier, findings);
    }

    /** Whether the pull request still has to be imported: also after an import that failed. */
    public boolean awaitsImport() {
        return imported == null && (state == ReviewState.REQUESTED || state == ReviewState.FAILED);
    }

    /** The change of the pull request is where the agents start. Returns false if nothing was to be imported. */
    public boolean imported(ImportedPullRequest pullRequest) {
        if (!awaitsImport()) {
            return false;
        }
        imported = Objects.requireNonNull(pullRequest, "pullRequest must not be null");
        state = ReviewState.IMPORTED;
        reason = null;
        publishEvent(PullRequestImportedEvent.of(workItemId));
        return true;
    }

    /** The import failed for good. The work item is blocked, and a retry imports again. */
    public boolean importFailed(String why) {
        if (!awaitsImport()) {
            return false;
        }
        state = ReviewState.FAILED;
        reason = Objects.requireNonNull(why, "why must not be null");
        return true;
    }

    /**
     * Computes the findings from the earlier ones and what each agent reported: an earlier finding is fixed only
     * if the agent of its role says so, an unknown number is ignored, and new ones are numbered in the order of the
     * reports. The same reports give the same findings, however often this is called.
     */
    public boolean assess(List<RoleReport> reports) {
        if (state != ReviewState.IMPORTED && state != ReviewState.FAILED) {
            return false;
        }
        var result = new ArrayList<ReviewFinding>();
        for (var finding : earlier) {
            var fixed = reports.stream()
                    .filter(report -> report.agentRole().equals(finding.agentRole()))
                    .anyMatch(report -> report.fixed().contains(finding.id()));
            result.add(finding.withState(fixed ? FindingState.FIXED : FindingState.OPEN));
        }
        var next = firstFindingId;
        for (var report : reports) {
            for (var found : report.findings()) {
                result.add(new ReviewFinding(
                        next++, report.agentRole(), found.severity(), found.category(), found.path(), found.line(),
                        found.problem(), found.consequence(), FindingState.NEW));
            }
        }
        findings = List.copyOf(result);
        return true;
    }

    /** The review is on the pull request. Repeating it records nothing. */
    public boolean posted(RunId run, String address) {
        if (state != ReviewState.IMPORTED && state != ReviewState.FAILED || imported == null) {
            return false;
        }
        state = ReviewState.POSTED;
        reviewUrl = Objects.requireNonNull(address, "address must not be null");
        reason = null;
        publishEvent(ReviewPostedEvent.of(workItemId, run, number, address, imported.head()));
        return true;
    }

    /** Posting cannot succeed by repeating it. */
    public boolean postingFailed(RunId run, String why) {
        if (state != ReviewState.IMPORTED && state != ReviewState.FAILED || imported == null) {
            return false;
        }
        state = ReviewState.FAILED;
        reason = Objects.requireNonNull(why, "why must not be null");
        publishEvent(DeliveryFailedEvent.of(workItemId, run, reason));
        return true;
    }

    /** The posting is recorded again for the run {@code run}, for an event that was lost or came twice. */
    public void republish(RunId run) {
        if (state == ReviewState.POSTED) {
            publishEvent(ReviewPostedEvent.of(workItemId, run, number, reviewUrl, imported.head()));
        }
    }

    /** The work item ended before the review was posted. A posted review stays. */
    public boolean withdraw() {
        if (state.ended()) {
            return false;
        }
        state = ReviewState.WITHDRAWN;
        return true;
    }

    /** The number that the next new finding of this pull request gets after this review. */
    public int nextFindingId() {
        return firstFindingId + (int) findings.stream().filter(f -> f.state() == FindingState.NEW).count();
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

    public int number() {
        return number;
    }

    /** The address of the pull request. */
    public String url() {
        return url;
    }

    public ReviewState state() {
        return state;
    }

    /** Null until the pull request is imported. */
    public ImportedPullRequest imported() {
        return imported;
    }

    /** The address of the posted review, or null. */
    public String reviewUrl() {
        return reviewUrl;
    }

    /** Set only while the review failed. */
    public String reason() {
        return reason;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public int firstFindingId() {
        return firstFindingId;
    }

    public List<ReviewFinding> earlier() {
        return earlier;
    }

    /** Empty until the reports of the agents were assessed. */
    public List<ReviewFinding> findings() {
        return findings;
    }

    /** What one agent reported: new findings, and the numbers of the earlier ones that it judged fixed. */
    public record RoleReport(String agentRole, List<NewFinding> findings, Set<Integer> fixed) {

        public RoleReport {
            findings = List.copyOf(findings);
            fixed = fixed.stream().collect(Collectors.toUnmodifiableSet());
        }
    }

    public record NewFinding(
            String severity, String category, String path, int line, String problem, String consequence) {}
}
