package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.WorkItemRejection.AnotherQuestion;
import dev.asf.workmanagement.core.WorkItemRejection.NotAllowed;
import dev.asf.workmanagement.core.WorkItemRejection.NotFound;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.util.function.Consumer;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Carries out what a person asks of a work item, under its lock. A refusal changes nothing. */
public final class WorkItemActions {

    private WorkItemActions() {}

    public static DomainCommandResponse apply(WorkItemRepository repository, WorkItemId id, Consumer<WorkItem> action) {
        try {
            return repository.update(id, action)
                    ? DomainCommandResponse.successResponse(id)
                    : DomainCommandResponse.failResponse(new NotFound());
        } catch (AnotherQuestionException e) {
            return DomainCommandResponse.failResponse(new AnotherQuestion());
        } catch (ActionNotAllowedException e) {
            return DomainCommandResponse.failResponse(new NotAllowed(e.status()));
        }
    }
}
