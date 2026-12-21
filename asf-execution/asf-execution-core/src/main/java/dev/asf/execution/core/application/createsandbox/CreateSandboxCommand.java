package dev.asf.execution.core.application.createsandbox;

import dev.asf.execution.core.domain.model.Changes;
import dev.asf.execution.core.domain.model.Purpose;
import dev.asf.execution.core.domain.model.SandboxKey;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Starts a sandbox with a checkout, or replaces the one with the same key. {@code start} is null for the head. */
public class CreateSandboxCommand extends DomainCommand {

    private final SandboxKey key;
    private final String repository;
    private final Changes start;
    private final Purpose purpose;

    public CreateSandboxCommand(SandboxKey key, String repository, Changes start) {
        this(key, repository, start, Purpose.WORK);
    }

    public CreateSandboxCommand(SandboxKey key, String repository, Changes start, Purpose purpose) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.key = key;
        this.repository = repository;
        this.start = start;
        this.purpose = purpose;
    }

    public SandboxKey key() {
        return key;
    }

    public String repository() {
        return repository;
    }

    public Changes start() {
        return start;
    }

    public Purpose purpose() {
        return purpose;
    }
}
