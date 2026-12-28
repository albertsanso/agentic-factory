package dev.asf.projectworkflow.core.application.retireworkflowversion;

import dev.asf.platform.kernel.WorkflowRef;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Retires a version that was published in the portal. Fails with a {@code WorkflowRefusal}. */
public class RetireWorkflowVersionCommand extends DomainCommand {

    private final WorkflowRef version;
    private final String reason;
    private final String actor;

    public RetireWorkflowVersionCommand(WorkflowRef version, String reason, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.version = version;
        this.reason = reason;
        this.actor = actor;
    }

    public WorkflowRef version() {
        return version;
    }

    public String reason() {
        return reason;
    }

    public String actor() {
        return actor;
    }
}
