package dev.asf.governance.core.application.openactiongate;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Opens a gate about an action on production. {@code action} says what would be started, with every input, in words
 * of the factory; {@code report} is what an agent wrote, or null. Repeating it opens none.
 */
public class OpenActionGateCommand extends DomainCommand {

    private final UUID gateId;
    private final WorkItemId workItemId;
    private final String stage;
    private final RunId runId;
    private final String digest;
    private final String role;
    private final String title;
    private final String action;
    private final String report;
    private final String agentRole;

    public OpenActionGateCommand(
            UUID gateId,
            WorkItemId workItemId,
            String stage,
            RunId runId,
            String digest,
            String role,
            String title,
            String action,
            String report,
            String agentRole) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.gateId = gateId;
        this.workItemId = workItemId;
        this.stage = stage;
        this.runId = runId;
        this.digest = digest;
        this.role = role;
        this.title = title;
        this.action = action;
        this.report = report;
        this.agentRole = agentRole;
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

    public String digest() {
        return digest;
    }

    public String role() {
        return role;
    }

    public String title() {
        return title;
    }

    public String action() {
        return action;
    }

    public String report() {
        return report;
    }

    public String agentRole() {
        return agentRole;
    }
}
