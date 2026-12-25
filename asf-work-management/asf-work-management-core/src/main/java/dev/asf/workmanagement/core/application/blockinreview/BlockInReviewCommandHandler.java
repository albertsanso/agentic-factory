package dev.asf.workmanagement.core.application.blockinreview;

import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class BlockInReviewCommandHandler extends DomainCommandHandler<BlockInReviewCommand> {

    private final WorkItemRepository repository;

    public BlockInReviewCommandHandler(WorkItemRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(BlockInReviewCommand command) {
        return repository.update(command.workItemId(), workItem -> workItem.blockInReview(command.after(), command.stage(), command.reason(), command.kind(), command.text(), command.roundsUsedBy()))
                ? DomainCommandResponse.successResponse(command.workItemId())
                : DomainCommandResponse.failResponse("Work item not found: " + command.workItemId());
    }
}
