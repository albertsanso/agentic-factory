package dev.asf.changedelivery.adapter.api;

import dev.asf.changedelivery.core.DeployedChange;
import dev.asf.changedelivery.api.RecentDeployment;
import dev.asf.changedelivery.core.application.findrecentdeployments.FindRecentDeploymentsQuery;
import java.time.Instant;
import dev.asf.changedelivery.api.PullRequestMerged;
import dev.asf.changedelivery.core.domain.model.MergeState;
import dev.asf.changedelivery.api.Diagnosability;
import dev.asf.changedelivery.api.DiagnosisOpening;
import dev.asf.changedelivery.api.DiagnosisView;
import dev.asf.changedelivery.core.DiagnosabilityCheck;
import dev.asf.changedelivery.core.DiagnosisDetails;
import dev.asf.changedelivery.core.application.finddiagnosability.FindDiagnosabilityQuery;
import dev.asf.changedelivery.core.application.finddiagnosisbuild.FindDiagnosisBuildQuery;
import dev.asf.changedelivery.core.application.opendiagnosis.OpenDiagnosisCommand;
import dev.asf.changedelivery.api.BranchChange;
import dev.asf.changedelivery.api.BranchHead;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.core.application.findbranchchange.FindBranchChangeQuery;
import dev.asf.changedelivery.core.application.findbranchhead.FindBranchHeadQuery;
import dev.asf.changedelivery.api.DeliveryStatus;
import dev.asf.changedelivery.api.FeedbackKind;
import dev.asf.changedelivery.api.PullRequestOutcome;
import dev.asf.changedelivery.api.PullRequestView;
import dev.asf.changedelivery.api.ReviewView;
import dev.asf.changedelivery.api.Reviewability;
import dev.asf.changedelivery.core.ReviewCheck;
import dev.asf.changedelivery.core.ReviewDetails;
import dev.asf.changedelivery.core.application.findreview.FindReviewQuery;
import dev.asf.changedelivery.core.application.findreviewability.FindReviewabilityQuery;
import dev.asf.changedelivery.core.application.openreview.OpenReviewCommand;
import dev.asf.changedelivery.core.PullRequestDetails;
import dev.asf.changedelivery.core.PullRequestEnd;
import dev.asf.changedelivery.core.application.finddelivers.FindDeliversQuery;
import dev.asf.changedelivery.core.application.findauthors.FindAuthorsQuery;
import dev.asf.changedelivery.core.application.findbycommit.FindByCommitQuery;
import dev.asf.changedelivery.core.application.findnameschecks.FindNamesChecksQuery;
import dev.asf.changedelivery.core.application.findpullrequest.FindPullRequestQuery;
import dev.asf.changedelivery.core.application.findpullrequestends.FindPullRequestEndsQuery;
import dev.asf.changedelivery.core.application.withdrawchangeset.WithdrawChangeSetCommand;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link ChangeDeliveryApi} to other contexts in the same process. */
public class ChangeDeliveryApiAdapter implements ChangeDeliveryApi {

    private final CommandBus commands;
    private final QueryBus queries;

    public ChangeDeliveryApiAdapter(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @Override
    public boolean delivers(String repository) {
        DomainQueryResponse<Boolean> response = queries.push(new FindDeliversQuery(repository));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
        return response.getResponse();
    }

    @Override
    public boolean namesChecks(String repository) {
        DomainQueryResponse<Boolean> response = queries.push(new FindNamesChecksQuery(repository));
        return response.getResponse();
    }

    @Override
    public List<RecentDeployment> productionDeployments(String repository, Instant since, Instant until) {
        DomainQueryResponse<List<DeployedChange>> response =
                queries.push(new FindRecentDeploymentsQuery(repository, since, until));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
        return response.getResponse().stream()
                .map(change -> new RecentDeployment(
                        change.commit(),
                        change.previousCommit(),
                        change.deployedAt(),
                        change.workItems(),
                        change.commits().stream()
                                .map(commit -> new RecentDeployment.Commit(commit.sha(), commit.subject()))
                                .toList()))
                .toList();
    }

    @Override
    public void withdraw(WorkItemId workItemId) {
        var response = commands.push(new WithdrawChangeSetCommand(workItemId));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
    }

    @Override
    public List<String> authors(WorkItemId workItemId) {
        DomainQueryResponse<List<String>> response = queries.push(new FindAuthorsQuery(workItemId));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
        return response.getResponse();
    }

    @Override
    public Optional<WorkItemId> findByCommit(String commit) {
        DomainQueryResponse<WorkItemId> response = queries.push(new FindByCommitQuery(commit));
        return response.isSuccess() ? Optional.of(response.getResponse()) : Optional.empty();
    }

    @Override
    public Reviewability reviewability(String repository, int number) {
        DomainQueryResponse<ReviewCheck> response = queries.push(new FindReviewabilityQuery(repository, number));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
        return switch (response.getResponse()) {
            case ReviewCheck.Reviewable(var url) -> new Reviewability.Reviewable(url);
            case ReviewCheck.Refused(var kind, var reason) ->
                new Reviewability.Refused(Reviewability.Kind.valueOf(kind.name()), reason);
            case ReviewCheck.Unavailable() -> new Reviewability.Unavailable();
        };
    }

    @Override
    public Optional<WorkItemId> openReview(WorkItemId workItemId, String repository, int number, String url) {
        var response = commands.push(new OpenReviewCommand(workItemId, repository, number, url));
        if (response.isSuccess()) {
            return Optional.empty();
        }
        if (response.getResponse() instanceof WorkItemId other) {
            return Optional.of(other);
        }
        throw new IllegalStateException(String.valueOf(response.getResponse()));
    }

    @Override
    public Optional<ReviewView> review(WorkItemId workItemId) {
        DomainQueryResponse<ReviewDetails> response = queries.push(new FindReviewQuery(workItemId));
        if (!response.isSuccess()) {
            return Optional.empty();
        }
        var review = response.getResponse();
        var imported = review.imported();
        return Optional.of(new ReviewView(
                review.repository(),
                review.number(),
                review.url(),
                imported == null ? null : imported.title(),
                imported == null ? null : imported.description(),
                review.earlier().stream()
                        .map(f -> new ReviewView.EarlierFinding(
                                f.id(), f.agentRole(), f.severity(), f.category(), f.path(), f.line(), f.problem()))
                        .toList()));
    }

    @Override
    public Diagnosability diagnosability(String repository, int number) {
        DomainQueryResponse<DiagnosabilityCheck> response =
                queries.push(new FindDiagnosabilityQuery(repository, number));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
        return switch (response.getResponse()) {
            case DiagnosabilityCheck.Diagnosable(var url, var commit) -> new Diagnosability.Diagnosable(url, commit);
            case DiagnosabilityCheck.Refused(var kind, var reason) ->
                new Diagnosability.Refused(Diagnosability.Kind.valueOf(kind.name()), reason);
            case DiagnosabilityCheck.Unavailable() -> new Diagnosability.Unavailable();
        };
    }

    @Override
    public Optional<WorkItemId> openDiagnosis(DiagnosisOpening opening) {
        var response = commands.push(new OpenDiagnosisCommand(
                opening.workItemId(), opening.repository(), opening.commit(), opening.number(), opening.url(),
                opening.branch(), opening.sinceCommit()));
        if (response.isSuccess()) {
            return Optional.empty();
        }
        if (response.getResponse() instanceof WorkItemId other) {
            return Optional.of(other);
        }
        throw new IllegalStateException(String.valueOf(response.getResponse()));
    }

    @Override
    public Optional<DiagnosisView> diagnosis(WorkItemId workItemId) {
        DomainQueryResponse<DiagnosisDetails> response = queries.push(new FindDiagnosisBuildQuery(workItemId));
        if (!response.isSuccess() || response.getResponse().build() == null) {
            return Optional.empty();
        }
        var details = response.getResponse();
        var build = details.build();
        return Optional.of(new DiagnosisView(
                details.repository(),
                details.commit(),
                details.number(),
                details.branch(),
                build.repeated(),
                build.checks().stream()
                        .map(c -> new DiagnosisView.Check(c.name(), c.url(), c.summary(), c.log()))
                        .toList(),
                build.otherChecks(),
                build.commits().stream()
                        .map(c -> new DiagnosisView.Commit(c.sha(), c.subject(), c.author()))
                        .toList(),
                build.title(),
                build.description()));
    }

    @Override
    public Optional<PullRequestView> find(WorkItemId workItemId) {
        DomainQueryResponse<PullRequestDetails> response = queries.push(new FindPullRequestQuery(workItemId));
        return response.isSuccess() ? Optional.of(view(response.getResponse())) : Optional.empty();
    }

    @Override
    public Map<WorkItemId, PullRequestOutcome> outcomes(Collection<WorkItemId> workItemIds) {
        DomainQueryResponse<List<PullRequestEnd>> response = queries.push(new FindPullRequestEndsQuery(workItemIds));
        return response.getResponse().stream()
                .collect(Collectors.toMap(
                        PullRequestEnd::workItemId,
                        end -> new PullRequestOutcome(
                                switch (end.status()) {
                                    case MERGED -> PullRequestOutcome.Ending.MERGED;
                                    case CLOSED -> PullRequestOutcome.Ending.CLOSED;
                                    default -> PullRequestOutcome.Ending.NONE;
                                },
                                end.returnedByReview(),
                                end.peopleCommitted(),
                                end.url(),
                                end.automatic())));
    }

    private static PullRequestView view(PullRequestDetails details) {
        return new PullRequestView(
                details.workItemId(),
                DeliveryStatus.valueOf(details.status().name()),
                details.number(),
                details.url(),
                details.branch(),
                details.commit(),
                details.reason(),
                details.mergeCommit(),
                details.checkedAt(),
                details.feedback().stream()
                        .map(f -> new PullRequestView.Feedback(
                                f.kinds().stream()
                                        .map(kind -> FeedbackKind.valueOf(kind.name()))
                                        .toList(),
                                f.at(),
                                f.summary(),
                                f.countsAsRound()))
                        .toList(),
                details.merging().automatic(),
                grounds(details.merging()));
    }

    private static PullRequestMerged.Grounds grounds(MergeState merging) {
        var grounds = merging.grounds();
        return Boolean.TRUE.equals(merging.automatic()) && grounds != null
                ? new PullRequestMerged.Grounds(
                        grounds.head(), grounds.tier(), grounds.policyVersion(), grounds.checks())
                : null;
    }

    @Override
    public Optional<BranchHead> branchHead(WorkItemId workItemId) {
        DomainQueryResponse<dev.asf.changedelivery.core.BranchHead> response =
                queries.push(new FindBranchHeadQuery(workItemId));
        return response.isSuccess()
                ? Optional.of(new BranchHead(response.getResponse().head(), response.getResponse().delivered()))
                : Optional.empty();
    }

    @Override
    public Optional<BranchChange> branchChange(WorkItemId workItemId) {
        DomainQueryResponse<dev.asf.changedelivery.core.BranchChange> response =
                queries.push(new FindBranchChangeQuery(workItemId));
        if (!response.isSuccess()) {
            return Optional.empty();
        }
        var found = response.getResponse();
        return Optional.of(new BranchChange(found.head(), found.delivered(), found.baseCommit(), found.patch()));
    }
}
