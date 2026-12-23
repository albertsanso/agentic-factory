package dev.asf.governance.core.application.activatepolicy;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Makes a published policy version the active one, for every assessment from now on. {@code against} is the version
 * that {@code actor} takes for the active one. Fails with a {@code PolicyRefusal}, having changed nothing.
 */
public class ActivatePolicyCommand extends DomainCommand {

    private final String version;
    private final String against;
    private final String reason;
    private final String actor;

    public ActivatePolicyCommand(String version, String against, String reason, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.version = version;
        this.against = against;
        this.reason = reason == null || reason.isBlank() ? null : reason.strip();
        this.actor = actor;
    }

    public String version() {
        return version;
    }

    public String against() {
        return against;
    }

    /** Null if none was given. */
    public String reason() {
        return reason;
    }

    public String actor() {
        return actor;
    }
}
