package dev.asf.changedelivery.core.application.openreview;

import dev.asf.changedelivery.core.domain.model.PullRequestReview;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.ReviewRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class OpenReviewCommandHandler extends DomainCommandHandler<OpenReviewCommand> {

    private final ReviewRepository reviews;
    private final DeliveryTargets targets;
    private final Clock clock;

    public OpenReviewCommandHandler(ReviewRepository reviews, DeliveryTargets targets, Clock clock) {
        this.reviews = reviews;
        this.targets = targets;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(OpenReviewCommand command) {
        var target = targets.find(command.repository()).orElse(null);
        if (target == null) {
            return DomainCommandResponse.failResponse("Not configured: " + command.repository());
        }
        var previous = reviews.findLastPosted(target.github(), command.number()).orElse(null);
        var review = PullRequestReview.request(
                command.workItemId(), command.repository(), target.github(), command.number(), command.url(),
                previous, clock.instant());
        return reviews.insertUnlessInProgress(review)
                .map(DomainCommandResponse::failResponse)
                .orElseGet(() -> DomainCommandResponse.successResponse(command.workItemId()));
    }
}
