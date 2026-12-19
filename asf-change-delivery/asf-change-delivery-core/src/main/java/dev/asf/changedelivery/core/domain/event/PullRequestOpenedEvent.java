package dev.asf.changedelivery.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** The pull request is open, or the change was empty: then {@code number} and {@code url} are null. */
public class PullRequestOpenedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final RunId runId;
    private final Integer number;
    private final String url;

    private PullRequestOpenedEvent(WorkItemId workItemId, RunId runId, Integer number, String url) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.runId = runId;
        this.number = number;
        this.url = url;
    }

    public static PullRequestOpenedEvent of(WorkItemId workItemId, RunId runId, Integer number, String url) {
        return new PullRequestOpenedEvent(workItemId, runId, number, url);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public RunId runId() {
        return runId;
    }

    public Integer number() {
        return number;
    }

    public String url() {
        return url;
    }
}
