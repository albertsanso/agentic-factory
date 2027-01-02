package dev.asf.workmanagement.core.application.requestincidentanalysis;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** The analysis of an incident in production, which no person asked for. Fails with the reason if there is none. */
public class RequestIncidentAnalysisCommand extends DomainCommand {

    private final WorkItemId id;
    private final String repository;
    private final String commit;
    private final String description;

    public RequestIncidentAnalysisCommand(WorkItemId id, String repository, String commit, String description) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.id = id;
        this.repository = repository;
        this.commit = commit;
        this.description = description;
    }

    public WorkItemId workItemId() {
        return id;
    }

    public String repository() {
        return repository;
    }

    public String commit() {
        return commit;
    }

    public String description() {
        return description;
    }
}
