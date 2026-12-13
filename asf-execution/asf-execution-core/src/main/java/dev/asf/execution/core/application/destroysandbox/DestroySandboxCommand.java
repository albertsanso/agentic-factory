package dev.asf.execution.core.application.destroysandbox;

import dev.asf.execution.core.domain.model.SandboxKey;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Has no effect if the sandbox does not exist. */
public class DestroySandboxCommand extends DomainCommand {

    private final SandboxKey key;

    public DestroySandboxCommand(SandboxKey key) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.key = key;
    }

    public SandboxKey key() {
        return key;
    }
}
