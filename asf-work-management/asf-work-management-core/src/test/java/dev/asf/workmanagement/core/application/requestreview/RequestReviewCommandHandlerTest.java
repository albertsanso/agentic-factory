package dev.asf.workmanagement.core.application.requestreview;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.api.PullRequestView;
import dev.asf.changedelivery.api.ReviewView;
import dev.asf.changedelivery.api.Reviewability;
import dev.asf.changedelivery.api.Reviewability.Kind;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.WorkKind;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.core.ReviewRejection;
import dev.asf.workmanagement.core.application.FakeProjects;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class RequestReviewCommandHandlerTest {

    private final List<WorkItem> created = new ArrayList<>();
    private final FakeProjects projects = new FakeProjects();
    private Reviewability reviewability = new Reviewability.Reviewable("https://example.test/pull/7");
    private Optional<WorkItemId> otherReview = Optional.empty();
    private boolean available = true;

    @Test
    void createsAWorkItemWithTheWorkflowForReviews() {
        var response = handle();

        assertTrue(response.isSuccess());
        assertEquals(new WorkflowRef("review", "1.0.0"), created.getFirst().workflow());
        assertEquals(7, created.getFirst().reviewNumber());
        assertEquals(created.getFirst().id(), response.getResponse());
    }

    @Test
    void aRefusalCreatesNothing() {
        Stream.of(Kind.values()).forEach(kind -> {
            reviewability = new Reviewability.Refused(kind, "because " + kind);

            var rejection = (ReviewRejection) handle().getResponse();

            var expected = kind == Kind.NOT_CONFIGURED || kind == Kind.NOT_FOUND
                    ? new ReviewRejection.Invalid("because " + kind)
                    : new ReviewRejection.Refused("because " + kind);
            assertEquals(expected, rejection);
        });
        reviewability = new Reviewability.Unavailable();
        assertEquals(new ReviewRejection.Unavailable(), handle().getResponse());
        assertTrue(created.isEmpty());
    }

    @Test
    void aRepositoryOfAnotherProjectLooksLikeAnUnknownOne() {
        projects.ofRepositories.put("demo", "theirs");
        assertEquals(
                new ReviewRejection.Invalid("The repository 'demo' is not configured for pull requests."),
                handle().getResponse());
        assertTrue(created.isEmpty());

        projects.ofRepositories.put("demo", "mine");
        // No reason is needed, also where intents need one.
        projects.iterations = new dev.asf.projectworkflow.api.ProjectView.Iterations(
                true, 2, java.math.BigDecimal.TEN, java.math.BigDecimal.TEN, 60, null);
        assertTrue(handle().isSuccess());
        assertEquals("mine", created.getFirst().project());
    }

    @Test
    void aMissingWorkflowForReviewsIsARefusal() {
        available = false;

        assertInstanceOf(ReviewRejection.Refused.class, handle().getResponse());
        assertTrue(created.isEmpty());
    }

    @Test
    void aReviewThatCameInBetweenIsNamedAndNothingIsKept() {
        var other = new WorkItemId(new UUID(0, 9));
        otherReview = Optional.of(other);

        var rejection = assertInstanceOf(ReviewRejection.Refused.class, handle().getResponse());

        assertTrue(rejection.reason().contains(other.toString()));
        assertTrue(created.isEmpty());
    }

    private org.albertsanso.commons.command.DomainCommandResponse handle() {
        return new RequestReviewCommandHandler(new Repository(), new Delivery(), projects, new ReviewWorkflows(), Clock.systemUTC())
                .handle(new RequestReviewCommand("api", "me", "demo", 7));
    }

    private class Repository implements WorkItemRepository {

        @Override
        public void create(Intent intent, WorkItem workItem) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void create(Intent intent, WorkItem workItem, Runnable alongside) {
            // All or nothing, as a transaction.
            alongside.run();
            created.add(workItem);
        }

        @Override
        public Optional<WorkItem> find(WorkItemId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<String> findRequester(UUID intentId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean update(WorkItemId id, Consumer<WorkItem> change) {
            throw new UnsupportedOperationException();
        }
    }

    private class Delivery implements ChangeDeliveryApi {

        @Override
        public Reviewability reviewability(String repository, int number) {
            return reviewability;
        }

        @Override
        public Optional<WorkItemId> openReview(WorkItemId workItemId, String repository, int number, String url) {
            return otherReview;
        }

        @Override
        public Optional<ReviewView> review(WorkItemId workItemId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean delivers(String repository) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void withdraw(WorkItemId workItemId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<String> authors(WorkItemId workItemId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<WorkItemId> findByCommit(String commit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public java.util.Map<WorkItemId, dev.asf.changedelivery.api.PullRequestOutcome> outcomes(
                java.util.Collection<WorkItemId> workItemIds) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<PullRequestView> find(WorkItemId workItemId) {
            throw new UnsupportedOperationException();
        }
    }

    private class ReviewWorkflows implements Workflows {

        @Override
        public CompiledWorkflow current() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<CompiledWorkflow> current(WorkKind kind) {
            return available
                    ? Optional.of(new CompiledWorkflow(
                            "review", "1.0.0", List.of(new CompiledWorkflow.Stage("review", "pull-request-reviewer")),
                            CompiledWorkflow.Result.REVIEW))
                    : Optional.empty();
        }

        @Override
        public Optional<CompiledWorkflow> find(WorkflowRef ref) {
            throw new UnsupportedOperationException();
        }
    }
}
