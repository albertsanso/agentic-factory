package dev.asf.execution.core.application.requestapplication;

import dev.asf.execution.core.domain.model.ApplicationRequest;
import dev.asf.execution.core.domain.model.SandboxKey;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Passes one request to the application of a sandbox. A command, as it may change something. */
public class RequestApplicationCommand extends DomainCommand {

    private final SandboxKey key;
    private final ApplicationRequest request;

    public RequestApplicationCommand(SandboxKey key, ApplicationRequest request) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.key = key;
        this.request = request;
    }

    public SandboxKey key() {
        return key;
    }

    public ApplicationRequest request() {
        return request;
    }
}
