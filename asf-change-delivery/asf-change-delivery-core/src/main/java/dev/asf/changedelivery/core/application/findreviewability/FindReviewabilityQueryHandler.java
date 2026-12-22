package dev.asf.changedelivery.core.application.findreviewability;

import dev.asf.changedelivery.core.ReviewCheck;
import dev.asf.changedelivery.core.ReviewCheck.Kind;
import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.ReviewRepository;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Asks the platform and the database, and fetches no code. */
public class FindReviewabilityQueryHandler extends DomainQueryHandler<FindReviewabilityQuery, ReviewCheck> {

    private static final System.Logger LOG = System.getLogger(FindReviewabilityQueryHandler.class.getName());

    private final DeliveryTargets targets;
    private final ChangeSetRepository changeSets;
    private final ReviewRepository reviews;
    private final SourceHost host;

    public FindReviewabilityQueryHandler(
            DeliveryTargets targets, ChangeSetRepository changeSets, ReviewRepository reviews, SourceHost host) {
        this.targets = targets;
        this.changeSets = changeSets;
        this.reviews = reviews;
        this.host = host;
    }

    @Override
    public DomainQueryResponse<ReviewCheck> handle(FindReviewabilityQuery query) {
        return DomainQueryResponse.sucessResponse(check(query.repository(), query.number()));
    }

    private ReviewCheck check(String repository, int number) {
        var target = targets.find(repository).orElse(null);
        if (target == null) {
            return new ReviewCheck.Refused(
                    Kind.NOT_CONFIGURED,
                    "The repository '" + repository + "' is not configured for pull requests.");
        }
        SourceHost.PullRequestState pullRequest;
        try {
            var credential = host.credential(target.github());
            pullRequest = host.pullRequest(credential, target.github(), number);
        } catch (DeliveryRefused refused) {
            return new ReviewCheck.Refused(Kind.NOT_FOUND, refused.getMessage());
        } catch (RuntimeException unavailable) {
            LOG.log(System.Logger.Level.WARNING, "Could not read pull request {0} of {1}: {2}", number,
                    target.github(), unavailable.getMessage());
            return new ReviewCheck.Unavailable();
        }
        if (pullRequest.headRepository() == null || !pullRequest.headRepository().equalsIgnoreCase(target.github())) {
            return new ReviewCheck.Refused(
                    Kind.FORK, "Pull requests from forks, or from a repository that is gone, are not reviewed.");
        }
        if (!pullRequest.open()) {
            return new ReviewCheck.Refused(
                    Kind.NOT_OPEN,
                    "Pull request " + number + " is " + (pullRequest.merged() ? "merged" : "closed") + ".");
        }
        if (ofTheFactory(target, number)) {
            return new ReviewCheck.Refused(
                    Kind.OF_THE_FACTORY,
                    "Pull request " + number + " was opened by the factory, whose workflow reviewed the change.");
        }
        var other = reviews.findInProgress(target.github(), number);
        if (other.isPresent()) {
            return new ReviewCheck.Refused(
                    Kind.IN_PROGRESS,
                    "Pull request " + number + " is being reviewed already, by work item " + other.get() + ".");
        }
        return new ReviewCheck.Reviewable(pullRequest.url());
    }

    private boolean ofTheFactory(DeliveryTarget target, int number) {
        return changeSets.repositoriesWithPullRequest(number).stream()
                .flatMap(name -> targets.find(name).stream())
                .anyMatch(other -> other.github().equalsIgnoreCase(target.github()));
    }
}
