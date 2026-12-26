package dev.asf.toolgateway.core.application.observeserver;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Look at this external server and report what it shows. */
public class ObserveServerCommand extends DomainCommand {

    private final String server;

    public ObserveServerCommand(String server) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.server = server;
    }

    public String server() {
        return server;
    }
}
