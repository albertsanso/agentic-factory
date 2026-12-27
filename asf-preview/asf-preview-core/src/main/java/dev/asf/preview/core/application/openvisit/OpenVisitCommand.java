package dev.asf.preview.core.application.openvisit;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * A person with a session of the portal wants to open the preview of a work item; answers with the address that does
 * it, once and within a minute. {@code session} is null for a caller with an API token, who gets none. Whether they may see the work item is checked by the caller and again at each request.
 */
public class OpenVisitCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String user;
    private final String session;

    public OpenVisitCommand(WorkItemId workItemId, String user, String session) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.user = user;
        this.session = session;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String user() {
        return user;
    }

    public String session() {
        return session;
    }
}
