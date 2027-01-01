package dev.asf.workmanagement.adapter.api;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.IntentIntake;
import dev.asf.workmanagement.core.IssueRefusal;
import dev.asf.workmanagement.core.OpenWork;
import dev.asf.workmanagement.core.WorkItemRejection;
import dev.asf.workmanagement.core.application.answerasrequester.AnswerAsRequesterCommand;
import dev.asf.workmanagement.core.application.findissuework.FindIssueWorkQuery;
import dev.asf.workmanagement.core.application.findsimilarwork.FindSimilarWorkQuery;
import dev.asf.workmanagement.core.application.submitissueintent.SubmitIssueIntentCommand;
import dev.asf.workmanagement.core.domain.model.IssueLink;
import java.util.List;
import java.util.Optional;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link IntentIntake} to other contexts in the same process. */
public class IntentIntakeAdapter implements IntentIntake {

    private final CommandBus commands;
    private final QueryBus queries;

    public IntentIntakeAdapter(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @Override
    public Submitted submit(IssueIntent intent) {
        var response = commands.push(new SubmitIssueIntentCommand(
                intent.label(),
                intent.user(),
                intent.repository(),
                intent.title(),
                intent.description(),
                new IssueLink(intent.url(), intent.number(), intent.account(), intent.labelledAt())));
        return response.isSuccess()
                ? new Submitted((WorkItemId) response.getResponse(), null)
                : new Submitted(null, Refusal.valueOf(((IssueRefusal) response.getResponse()).name()));
    }

    @Override
    public Optional<WorkItemId> started(String label) {
        DomainQueryResponse<WorkItemId> response = queries.push(new FindIssueWorkQuery(label));
        return response.isSuccess() ? Optional.of(response.getResponse()) : Optional.empty();
    }

    @Override
    public List<WorkItemId> similar(String user, String repository, String text) {
        DomainQueryResponse<Object> response = queries.push(new FindSimilarWorkQuery(user, repository, text));
        // A refusal means that there is nothing that this user may see.
        return response.isSuccess()
                ? ((List<?>) response.getResponse()).stream().map(work -> ((OpenWork) work).id()).toList()
                : List.of();
    }

    @Override
    public Answered answer(WorkItemId workItem, String user, String question, String text) {
        var response = commands.push(new AnswerAsRequesterCommand(workItem, user, question, text));
        if (response.isSuccess()) {
            return Answered.TAKEN;
        }
        return response.getResponse() instanceof WorkItemRejection.NotFound ? Answered.NOT_ALLOWED : Answered.CLOSED;
    }
}
