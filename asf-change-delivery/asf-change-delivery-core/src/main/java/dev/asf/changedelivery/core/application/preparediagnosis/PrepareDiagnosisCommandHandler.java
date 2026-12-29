package dev.asf.changedelivery.core.application.preparediagnosis;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.changedelivery.core.BuildJudge;
import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.DiagnosisPosting;
import dev.asf.changedelivery.core.domain.model.BuildDiagnosis;
import dev.asf.changedelivery.core.domain.model.DiagnosedBuild;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.changedelivery.core.domain.port.Credential;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.DiagnosisRepository;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import dev.asf.changedelivery.core.domain.port.Workspace;
import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Judges the build of a requested diagnosis and, if it is broken, gives the agent what it needs: the failed checks
 * and the code. A flaky build gets its comment at once, and no agent. Slow, so it runs outside any workflow; while
 * the build is repeated it is called again at every look. A failure that repeating cannot fix blocks the work item.
 */
public class PrepareDiagnosisCommandHandler extends DomainCommandHandler<PrepareDiagnosisCommand> {

    /** The failed jobs whose output is kept. */
    static final int MAX_JOBS = 5;

    static final int MAX_COMMITS = 50;

    private final DiagnosisRepository diagnoses;
    private final ChangeSetRepository locks;
    private final DeliveryTargets targets;
    private final WorkItemApi workItems;
    private final RunApi runs;
    private final SourceHost host;
    private final Workspace workspace;
    private final BuildJudge judge;
    private final DiagnosisPosting posting;

    public PrepareDiagnosisCommandHandler(
            DiagnosisRepository diagnoses,
            ChangeSetRepository locks,
            DeliveryTargets targets,
            WorkItemApi workItems,
            RunApi runs,
            SourceHost host,
            Workspace workspace,
            BuildJudge judge,
            DiagnosisPosting posting) {
        this.diagnoses = diagnoses;
        this.locks = locks;
        this.targets = targets;
        this.workItems = workItems;
        this.runs = runs;
        this.host = host;
        this.workspace = workspace;
        this.judge = judge;
        this.posting = posting;
    }

    @Override
    public DomainCommandResponse handle(PrepareDiagnosisCommand command) {
        var id = command.workItemId();
        var workItem = workItems.find(id).orElse(null);
        if (workItem == null) {
            return DomainCommandResponse.failResponse("Work item not found: " + id);
        }
        // One preparation at a time per work item.
        locks.exclusively(id, () -> {
            diagnoses.find(id)
                    .filter(BuildDiagnosis::awaitsPreparation)
                    .ifPresent(diagnosis -> prepare(diagnosis, workItem));
            return null;
        });
        return DomainCommandResponse.successResponse(id);
    }

    private void prepare(BuildDiagnosis diagnosis, WorkItemView workItem) {
        var id = diagnosis.workItemId();
        var status = workItem.status();
        if (status == WorkItemStatus.CANCELLED || status == WorkItemStatus.DONE) {
            diagnoses.update(id, BuildDiagnosis::withdraw, () -> {});
            return;
        }
        if (status == WorkItemStatus.BLOCKED) {
            // The failure is recorded already; a retry requests the preparation again.
            return;
        }
        try {
            look(diagnosis);
        } catch (DeliveryRefused refused) {
            diagnoses.update(
                    id,
                    stored -> stored.preparationFailed(refused.getMessage()),
                    () -> workItems.block(id, null, refused.getMessage(), List.of()));
        }
    }

    private void look(BuildDiagnosis diagnosis) {
        var id = diagnosis.workItemId();
        var target = targets.find(diagnosis.repository())
                .orElseThrow(() -> new DeliveryRefused(
                        "The repository '" + diagnosis.repository() + "' is not configured for pull requests."));
        var credential = host.credential(target.github());
        var pullRequest = diagnosis.number() == null
                ? null
                : host.pullRequest(credential, target.github(), diagnosis.number());
        if (pullRequest != null) {
            if (!pullRequest.open()) {
                var reason = pullRequest.merged() ? "pull request merged" : "pull request closed";
                diagnoses.update(id, BuildDiagnosis::withdraw, () -> workItems.closed(id, reason));
                return;
            }
            if (pullRequest.headRepository() == null
                    || !pullRequest.headRepository().equalsIgnoreCase(target.github())) {
                throw new DeliveryRefused(
                        "Builds of pull requests from forks, or from a repository that is gone, are not diagnosed.");
            }
        }
        var judged = judge.judge(credential, target, diagnosis.commit(), SourceHost.LogSize.DIAGNOSIS, true);
        switch (judged.outcome()) {
            case RUNNING, REPEATING -> diagnoses.update(id, BuildDiagnosis::repeating, () -> {});
            case PASSED, UNDECIDED -> throw new DeliveryRefused(
                    "The build of " + diagnosis.commit() + " no longer fails: there is nothing to diagnose.");
            case FLAKY -> posting.postFlaky(diagnosis, credential);
            case BROKEN -> start(diagnosis, target, credential, pullRequest, judged);
        }
    }

    private void start(
            BuildDiagnosis diagnosis,
            DeliveryTarget target,
            Credential credential,
            SourceHost.PullRequestState pullRequest,
            BuildJudge.Judgement judged) {
        var id = diagnosis.workItemId();
        var repository = target.github();
        var failed = judged.failed();
        var checks = failed.stream()
                .limit(MAX_JOBS)
                .map(c -> new DiagnosedBuild.Check(c.name(), c.url(), c.summary(), c.log()))
                .toList();
        var others = failed.stream().skip(MAX_JOBS).map(SourceHost.Check::name).toList();
        CodeChange change;
        List<SourceHost.CommitSummary> commits;
        String title = null;
        String description = null;
        String author = null;
        if (pullRequest != null) {
            var base = host.branchHead(credential, repository, pullRequest.baseBranch());
            var mergeBase = host.mergeBase(credential, repository, base, diagnosis.commit());
            var fetched = workspace.importBranch(
                    credential, repository, diagnosis.commit(), base, mergeBase, false);
            change = new CodeChange(fetched.baseCommit(), fetched.patch(), false);
            commits = List.of();
            title = pullRequest.title();
            description = pullRequest.body();
            author = pullRequest.author();
        } else {
            // The code of the failed commit as it is, with its history.
            change = new CodeChange(diagnosis.commit(), Patch.of(new byte[0]), false);
            commits = host.commitsSince(
                    credential, repository, diagnosis.sinceCommit(), diagnosis.commit(), MAX_COMMITS);
            author = commits.stream()
                    .filter(c -> c.sha().equals(diagnosis.commit()))
                    .map(SourceHost.CommitSummary::login)
                    .filter(java.util.Objects::nonNull)
                    .findFirst()
                    .orElse(null);
        }
        var build = new DiagnosedBuild(
                judged.repeated(),
                checks,
                others,
                commits.stream().map(c -> new DiagnosedBuild.Commit(c.sha(), c.subject(), c.author())).toList(),
                title,
                description,
                author);
        var importId = UUID.nameUUIDFromBytes(
                ("diagnosis:" + id + ":" + diagnosis.commit()).getBytes(StandardCharsets.UTF_8));
        // One transaction: the starting point of the run and the event that starts it come together.
        diagnoses.update(id, stored -> stored.prepared(build), () -> runs.importChange(id, importId, change));
    }
}
