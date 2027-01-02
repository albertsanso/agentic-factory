package dev.asf.operations.core.application.approverunbook;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** A person approves a version as it is. Fails with a {@code RunbookRejection}. */
public class ApproveRunbookCommand extends DomainCommand {

    private final String person;
    private final String name;
    private final String version;
    private final String digest;
    private final String reason;

    public ApproveRunbookCommand(String person, String name, String version, String digest, String reason) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.person = person;
        this.name = name;
        this.version = version;
        this.digest = digest;
        this.reason = reason;
    }

    public String person() {
        return person;
    }

    public String runbook() {
        return name;
    }

    public String version() {
        return version;
    }

    public String digest() {
        return digest;
    }

    public String reason() {
        return reason;
    }
}
