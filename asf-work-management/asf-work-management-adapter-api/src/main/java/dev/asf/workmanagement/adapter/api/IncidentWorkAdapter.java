package dev.asf.workmanagement.adapter.api;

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
    public Optional<String> open(WorkItemId id, String repository, String commit, String description) {
        var response = commands.push(new RequestIncidentAnalysisCommand(id, repository, commit, description));
        return response.isSuccess() ? Optional.empty() : Optional.of(String.valueOf(response.getResponse()));
    }
}
