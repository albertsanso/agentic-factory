package dev.asf.governance.core.application.requestgatechanges;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** {@code approver} asks as {@code role} for changes to the change with the digest {@code change}. */
public class RequestGateChangesCommand extends DomainCommand {

    private final UUID gateId;
    private final String approver;
    private final String role;
    private final String change;
    private final String comment;

    public RequestGateChangesCommand(UUID gateId, String approver, String role, String change, String comment) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.gateId = gateId;
        this.approver = approver;
        this.role = role;
        this.change = change;
        this.comment = comment;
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

    public String comment() {
        return comment;
    }
}
