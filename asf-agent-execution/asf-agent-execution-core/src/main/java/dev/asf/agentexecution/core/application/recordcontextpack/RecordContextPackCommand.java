package dev.asf.agentexecution.core.application.recordcontextpack;

import dev.asf.agentexecution.core.domain.model.ContextPack;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Records what an attempt was given. Fails if the claim has ended. Repeating it changes nothing. */
public class RecordContextPackCommand extends DomainCommand {

    private final ContextPack pack;

    public RecordContextPackCommand(ContextPack pack) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.pack = pack;
    }

    public ContextPack pack() {
        return pack;
    }
}
