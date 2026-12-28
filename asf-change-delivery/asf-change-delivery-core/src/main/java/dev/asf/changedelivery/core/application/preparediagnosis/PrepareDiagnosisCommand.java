package dev.asf.changedelivery.core.application.preparediagnosis;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** The failed build of a diagnosis is to be looked at. Repeating it prepares once. */
public class PrepareDiagnosisCommand extends DomainCommand {

    private final WorkItemId workItemId;

    public PrepareDiagnosisCommand(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
