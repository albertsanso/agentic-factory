package dev.asf.governance.core.application.decidemergesample;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** A review of the merge {@code mergeCommit}: no defect, or a defect with a description. Fails with a {@code MergeRefusal}. */
public class DecideMergeSampleCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String mergeCommit;
    private final boolean defect;
    private final String description;
    private final String actor;

    public DecideMergeSampleCommand(WorkItemId workItemId, String mergeCommit, boolean defect, String description, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.mergeCommit = mergeCommit;
        this.defect = defect;
        this.description = description;
        this.actor = actor;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String mergeCommit() {
        return mergeCommit;
    }

    public boolean defect() {
        return defect;
    }

    public String description() {
        return description;
    }

    public String actor() {
        return actor;
    }
}
