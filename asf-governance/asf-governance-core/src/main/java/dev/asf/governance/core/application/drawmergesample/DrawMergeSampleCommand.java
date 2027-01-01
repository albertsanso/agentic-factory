package dev.asf.governance.core.application.drawmergesample;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** A pull request was merged; {@code automatic} says that the factory did it. Only such a merge is drawn for review or not, once. */
public class DrawMergeSampleCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String mergeCommit;
    private final boolean automatic;

    public DrawMergeSampleCommand(WorkItemId workItemId, String mergeCommit, boolean automatic) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.mergeCommit = mergeCommit;
        this.automatic = automatic;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String mergeCommit() {
        return mergeCommit;
    }

    public boolean automatic() {
        return automatic;
    }
}
