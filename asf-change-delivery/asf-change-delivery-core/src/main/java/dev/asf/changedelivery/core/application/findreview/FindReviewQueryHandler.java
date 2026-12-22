package dev.asf.changedelivery.core.application.findreview;

import dev.asf.changedelivery.core.ReviewDetails;
import dev.asf.changedelivery.core.domain.port.ReviewRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindReviewQueryHandler extends DomainQueryHandler<FindReviewQuery, ReviewDetails> {

    private final ReviewRepository reviews;

    public FindReviewQueryHandler(ReviewRepository reviews) {
        this.reviews = reviews;
    }

    @Override
    public DomainQueryResponse<ReviewDetails> handle(FindReviewQuery query) {
        return reviews.find(query.workItemId())
                .map(ReviewDetails::from)
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
