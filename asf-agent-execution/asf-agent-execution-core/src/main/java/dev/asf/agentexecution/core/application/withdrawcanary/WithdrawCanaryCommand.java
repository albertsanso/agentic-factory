package dev.asf.agentexecution.core.application.withdrawcanary;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Ends a canary, so that new work gets the released version. Work that has the version of the canary keeps it. Fails
 * with a {@code CanaryRejection}, having changed nothing.
 */
public class WithdrawCanaryCommand extends DomainCommand {

    private final String role;
    private final UUID canary;
    private final String actor;
    private final String reason;

    public WithdrawCanaryCommand(String role, UUID canary, String actor, String reason) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.role = role;
        this.canary = canary;
        this.actor = actor;
        this.reason = reason == null || reason.isBlank() ? null : reason.strip();
    }

    public String role() {
        return role;
    }

    public UUID canary() {
        return canary;
    }

    public String actor() {
        return actor;
    }

    public String reason() {
        return reason;
    }
}
