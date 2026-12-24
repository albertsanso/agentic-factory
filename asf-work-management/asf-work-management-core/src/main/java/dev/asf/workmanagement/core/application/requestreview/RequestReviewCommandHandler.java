package dev.asf.workmanagement.core.application.requestreview;

import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.api.Reviewability;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.WorkKind;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.core.ReviewRejection;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Checks the request at once, so that the caller learns of a mistake; the pull request is imported later. A refusal
 * creates nothing.
 */
public class RequestReviewCommandHandler extends DomainCommandHandler<RequestReviewCommand> {

    private final WorkItemRepository repository;
    private final ChangeDeliveryApi delivery;
    private final Projects projects;
    private final Workflows workflows;
    private final Clock clock;

    public RequestReviewCommandHandler(
            WorkItemRepository repository, ChangeDeliveryApi delivery, Projects projects, Workflows workflows,
            Clock clock) {
        this.repository = repository;
        this.delivery = delivery;
        this.projects = projects;
        this.workflows = workflows;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(RequestReviewCommand command) {
        var workflow = workflows.current(WorkKind.REVIEW).orElse(null);
        if (workflow == null) {
            return refused(new ReviewRejection.Refused(
                    "Reviews of pull requests are not available: no workflow for them is configured."));
        }
        var project = projects.ofRepository(command.repository()).key();
        if (!projects.accessOf(command.requester()).allows(project)) {
            // The same answer as for a repository that change delivery does not know.
            return refused(new ReviewRejection.Invalid(
                    "The repository '%s' is not configured for pull requests.".formatted(command.repository())));
        }
        var number = command.pullRequest();
        switch (delivery.reviewability(command.repository(), number)) {
            case Reviewability.Unavailable() -> {
                return refused(new ReviewRejection.Unavailable());
            }
            case Reviewability.Refused(var kind, var reason) -> {
                return refused(switch (kind) {
                    case NOT_CONFIGURED, NOT_FOUND -> new ReviewRejection.Invalid(reason);
                    case NOT_OPEN, FORK, OF_THE_FACTORY, IN_PROGRESS -> new ReviewRejection.Refused(reason);
                });
            }
            case Reviewability.Reviewable(var url) -> {
                var intent = Intent.createNew(
                        command.channel(),
                        command.requester(),
                        command.repository(),
                        "Review pull request #%d of %s: %s".formatted(number, command.repository(), url),
                        clock.instant());
                var workItem = WorkItem.createReview(intent, project, workflow.ref(), number, url);
                try {
                    repository.create(intent, workItem, () -> delivery
                            .openReview(workItem.id(), command.repository(), number, url)
                            .ifPresent(other -> {
                                throw new InProgress(other);
                            }));
                } catch (InProgress e) {
                    // Another request came in between.
                    return refused(new ReviewRejection.Refused(
                            "Pull request " + number + " is being reviewed already, by work item " + e.other + "."));
                }
                return DomainCommandResponse.successResponse(workItem.id());
            }
        }
    }

    private static DomainCommandResponse refused(ReviewRejection rejection) {
        return DomainCommandResponse.failResponse(rejection);
    }

    /** Undoes the creation of the work item. */
    private static final class InProgress extends RuntimeException {

        private final transient WorkItemId other;

        InProgress(WorkItemId other) {
            this.other = other;
        }
    }
}
