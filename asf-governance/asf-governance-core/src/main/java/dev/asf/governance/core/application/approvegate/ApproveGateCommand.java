package dev.asf.governance.core.application.approvegate;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** {@code approver} approves for {@code role} the change with the digest {@code change}. */
public class ApproveGateCommand extends DomainCommand {

    private final UUID gateId;
    private final String approver;
    private final String role;
    private final String change;

    public ApproveGateCommand(UUID gateId, String approver, String role, String change) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.gateId = gateId;
        this.approver = approver;
        this.role = role;
        this.change = change;
    }

    public UUID gateId() {
        return gateId;
    }

    public String approver() {
        return approver;
    }

    public String role() {
        return role;
    }

    public String change() {
        return change;
    }
}
