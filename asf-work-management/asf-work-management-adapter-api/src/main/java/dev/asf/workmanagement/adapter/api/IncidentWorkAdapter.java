package dev.asf.workmanagement.adapter.api;

import dev.asf.workmanagement.core.IntentRejection;
import dev.asf.workmanagement.core.application.submitintent.SubmitIntentCommand;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.IncidentWork;
import dev.asf.workmanagement.core.application.requestincidentanalysis.RequestIncidentAnalysisCommand;
import java.util.Optional;
import org.albertsanso.commons.command.CommandBus;

public class IncidentWorkAdapter implements IncidentWork {

    private final CommandBus commands;

    public IncidentWorkAdapter(CommandBus commands) {
        this.commands = commands;
    }

    @Override
    public Hotfix hotfix(String requester, String repository, String text, String urgentReason) {
        var response = commands.push(new SubmitIntentCommand("incident", requester, repository, text, urgentReason));
        if (response.isSuccess()) {
            return new Hotfix((WorkItemId) response.getResponse(), null);
        }
        return new Hotfix(null, switch ((IntentRejection) response.getResponse()) {
            case IntentRejection.UnknownRepository(var name) -> "The repository '" + name + "' is not configured.";
            case IntentRejection.RepositoriesUnavailable() -> "The repositories cannot be listed at the moment.";
            case IntentRejection.UrgentReasonMissing(var project) ->
                    "The project '" + project + "' needs a reason for urgent work.";
        });
    }

    @Override
    public Optional<String> open(WorkItemId id, String repository, String commit, String description) {
        var response = commands.push(new RequestIncidentAnalysisCommand(id, repository, commit, description));
        return response.isSuccess() ? Optional.empty() : Optional.of(String.valueOf(response.getResponse()));
    }
}
