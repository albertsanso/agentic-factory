package dev.asf.preview.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A version of a preview is ready. */
public class PreviewVersionShownEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final int generation;
    private final String version;

    private PreviewVersionShownEvent(WorkItemId workItemId, int generation, String version) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.generation = generation;
        this.version = version;
    }

    public static PreviewVersionShownEvent of(WorkItemId workItemId, int generation, String version) {
        return new PreviewVersionShownEvent(workItemId, generation, version);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public int generation() {
        return generation;
    }

    public String version() {
        return version;
    }
}
