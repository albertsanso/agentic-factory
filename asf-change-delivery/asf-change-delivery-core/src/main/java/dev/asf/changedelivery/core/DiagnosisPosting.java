package dev.asf.changedelivery.core;

import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.core.domain.model.BuildDiagnosis;
import dev.asf.changedelivery.core.domain.model.DiagnosisState;
import dev.asf.changedelivery.core.domain.port.BuildFailureRepository;
import dev.asf.changedelivery.core.domain.port.Credential;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.DiagnosisRepository;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Posts the one comment of a diagnosis: a comment review on a pull request, or a comment on the failed commit of a
 * branch. The caller holds the lock of the work item. A comment of the factory with the marker that is there already
 * is adopted, as it was posted before a crash. A failure that repeating cannot fix is recorded as {@code FAILED};
 * any other exception leaves the event to be retried.
 */
public class DiagnosisPosting {

    private final DiagnosisRepository diagnoses;
    private final DeliveryTargets targets;
    private final WorkItemApi workItems;
    private final StageResults stageResults;
    private final BuildFailureRepository failures;
    private final SourceHost host;
    /** What has happened on the watched branch since this diagnosis was requested, to be said; empty if nothing. */
    private final Function<BuildDiagnosis, Optional<String>> sinceThen;

    public DiagnosisPosting(
            DiagnosisRepository diagnoses,
            DeliveryTargets targets,
            WorkItemApi workItems,
            StageResults stageResults,
            BuildFailureRepository failures,
            SourceHost host,
            Function<BuildDiagnosis, Optional<String>> sinceThen) {
        this.diagnoses = diagnoses;
        this.targets = targets;
        this.workItems = workItems;
        this.stageResults = stageResults;
        this.failures = failures;
        this.host = host;
        this.sinceThen = sinceThen;
    }

    public Optional<BuildDiagnosis> diagnosisOf(WorkItemId id) {
        return diagnoses.find(id);
    }

    /** After the stage of the agent: posts what it found. */
    public void post(RunId run, WorkItemView workItem, BuildDiagnosis diagnosis) {
        var id = diagnosis.workItemId();
        if (diagnosis.state() == DiagnosisState.POSTED) {
            diagnoses.update(id, stored -> {
                stored.republish(run);
                return true;
            }, () -> {});
            return;
        }
        if (diagnosis.state() == DiagnosisState.WITHDRAWN) {
            return;
        }
        if (workItem.status() == WorkItemStatus.CANCELLED) {
            diagnoses.update(id, BuildDiagnosis::withdraw, () -> {});
            return;
        }
        try {
            publish(run, diagnosis);
        } catch (DeliveryRefused refused) {
            diagnoses.update(id, stored -> stored.postingFailed(run, refused.getMessage()), () -> {});
        }
    }

    private void publish(RunId run, BuildDiagnosis diagnosis) {
        var id = diagnosis.workItemId();
        var target = targets.find(diagnosis.repository())
                .orElseThrow(() -> new DeliveryRefused(
                        "The repository '" + diagnosis.repository() + "' is not configured for pull requests."));
        var credential = host.credential(target.github());
        var newer = sinceThen.apply(diagnosis).orElse(null);
        if (diagnosis.number() != null) {
            var pullRequest = host.pullRequest(credential, diagnosis.github(), diagnosis.number());
            if (!pullRequest.open()) {
                var reason = pullRequest.merged() ? "pull request merged" : "pull request closed";
                diagnoses.update(id, BuildDiagnosis::withdraw, () -> workItems.closed(id, reason));
                return;
            }
            if (!diagnosis.commit().equals(pullRequest.head())) {
                newer = "Newer commits were pushed since and were not looked at.";
            }
        }
        var found = stageResults.diagnosis(id)
                .orElseThrow(() -> new DeliveryRefused("The run stored no diagnosis."));
        var address = comment(credential, diagnosis, DiagnosisText.compose(diagnosis, found, newer));
        diagnoses.update(id, stored -> stored.posted(run, address), () -> {});
    }

    /** The comment on a build that turned out flaky, which needs no agent. */
    public void postFlaky(BuildDiagnosis diagnosis, Credential credential) {
        var checks = failures.find(diagnosis.github(), diagnosis.commit())
                .map(failure -> failure.checks())
                .orElse(List.of());
        var address = comment(credential, diagnosis, DiagnosisText.flaky(diagnosis, checks));
        var author = diagnosis.number() != null
                ? null
                : host.commitsSince(credential, diagnosis.github(), null, diagnosis.commit(), 1).stream()
                        .map(SourceHost.CommitSummary::login)
                        .findFirst()
                        .orElse(null);
        diagnoses.update(diagnosis.workItemId(), stored -> stored.flakyPosted(address, author), () -> {});
    }

    /** Posts {@code body} unless the comment of this work item is there, and returns its address. */
    private String comment(Credential credential, BuildDiagnosis diagnosis, String body) {
        var marker = DiagnosisText.marker(diagnosis.workItemId());
        var own = host.ownLogin();
        if (diagnosis.number() != null) {
            var existing = host.reviews(credential, diagnosis.github(), diagnosis.number()).stream()
                    .filter(review -> own.equals(review.login()))
                    .filter(review -> review.body() != null && review.body().contains(marker))
                    .findFirst();
            if (existing.isPresent()) {
                return Optional.ofNullable(existing.get().url()).orElse(diagnosis.url());
            }
            return host.postReview(
                    credential, diagnosis.github(), diagnosis.number(), diagnosis.commit(), body, List.of());
        }
        return host.commitComments(credential, diagnosis.github(), diagnosis.commit()).stream()
                .filter(comment -> own.equals(comment.login()))
                .filter(comment -> comment.body() != null && comment.body().contains(marker))
                .map(SourceHost.CommitComment::url)
                .findFirst()
                .orElseGet(() -> host.commentOnCommit(credential, diagnosis.github(), diagnosis.commit(), body));
    }
}
