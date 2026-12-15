package dev.asf.governance.core.application.opengate;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Opens the gate with the ID {@code gateId}; repeating it opens none. */
public class OpenGateCommand extends DomainCommand {

    private final UUID gateId;
    private final WorkItemId workItemId;
    private final String stage;
    private final RunId runId;
    private final List<String> roles;

    public OpenGateCommand(UUID gateId, WorkItemId workItemId, String stage, RunId runId, List<String> roles) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.gateId = gateId;
        this.workItemId = workItemId;
        this.stage = stage;
        this.runId = runId;
        this.roles = List.copyOf(roles);
    }

    public UUID gateId() {
        return gateId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String stage() {
        return stage;
    }

    public RunId runId() {
        return runId;
    }

    public List<String> roles() {
        return roles;
    }
}
