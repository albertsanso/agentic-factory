package dev.asf.execution.core.application.startapplication;

import dev.asf.execution.core.domain.model.ApplicationStart;
import dev.asf.execution.core.domain.model.SandboxKey;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Starts the application of a sandbox and says how that ended. */
public class StartApplicationCommand extends DomainCommand {

    private final SandboxKey key;
    private final ApplicationStart start;

    public StartApplicationCommand(SandboxKey key, ApplicationStart start) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.key = key;
        this.start = start;
    }

    public SandboxKey key() {
        return key;
    }

    public ApplicationStart start() {
        return start;
    }
}
