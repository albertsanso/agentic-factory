package dev.asf.workmanagement.core.application.applyproposal;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** The run of a proposal ended. {@code failure} says why it failed, or is null. Repeating it changes nothing. */
public class ApplyProposalCommand extends DomainCommand {

    private final WorkItemId proposalId;
    private final String failure;

    public ApplyProposalCommand(WorkItemId proposalId, String failure) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.proposalId = proposalId;
        this.failure = failure;
    }

    public WorkItemId proposalId() {
        return proposalId;
    }

    public String failure() {
        return failure;
    }
}
