package dev.asf.preview.core.application.routevisit;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Where a request with this cookie to the preview of this work item goes; answers with a {@code Route}. A command, as
 * it remembers which version the visit has seen.
 */
public class RouteVisitCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String cookie;

    public RouteVisitCommand(WorkItemId workItemId, String cookie) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.cookie = cookie;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String cookie() {
        return cookie;
    }
}
