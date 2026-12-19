package dev.asf.changedelivery.adapter.api;

import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.api.DeliveryStatus;
import dev.asf.changedelivery.api.FeedbackKind;
import dev.asf.changedelivery.api.PullRequestView;
import dev.asf.changedelivery.core.PullRequestDetails;
import dev.asf.changedelivery.core.application.finddelivers.FindDeliversQuery;
import dev.asf.changedelivery.core.application.findauthors.FindAuthorsQuery;
import dev.asf.changedelivery.core.application.findbycommit.FindByCommitQuery;
import dev.asf.changedelivery.core.application.findpullrequest.FindPullRequestQuery;
import dev.asf.changedelivery.core.application.withdrawchangeset.WithdrawChangeSetCommand;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.Optional;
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
    public Optional<PullRequestView> find(WorkItemId workItemId) {
        DomainQueryResponse<PullRequestDetails> response = queries.push(new FindPullRequestQuery(workItemId));
        return response.isSuccess() ? Optional.of(view(response.getResponse())) : Optional.empty();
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
                        .toList());
    }
}
