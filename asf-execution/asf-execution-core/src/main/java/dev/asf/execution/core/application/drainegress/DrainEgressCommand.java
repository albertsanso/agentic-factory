package dev.asf.execution.core.application.drainegress;

import dev.asf.execution.core.domain.model.EgressRecord;
import dev.asf.execution.core.domain.model.SandboxKey;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Answers with a {@code List<EgressRecord>}: the requests not returned yet. Each is returned once. */
public class DrainEgressCommand extends DomainCommand {

    private final SandboxKey key;

    public DrainEgressCommand(SandboxKey key) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.key = key;
    }

    public SandboxKey key() {
        return key;
    }
}
