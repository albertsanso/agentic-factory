package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.changedelivery.core.domain.model.ImportedPullRequest;
import dev.asf.changedelivery.core.domain.model.PullRequestReview;
import dev.asf.changedelivery.core.domain.port.ReviewRepository;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The reviews of pull requests in the database. */
@SpringBootTest(properties = {
    "asf.outbox.poll-interval=PT1H",
    "asf.agents-dir=../config/agents",
    "asf.policies-dir=../config/policies",
    "asf.quality-file=../config/quality.yaml"
})
class ReviewPersistenceTest {

    @TestConfiguration
    static class Database {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:17-alpine");
        }
    }

    @org.junit.jupiter.api.io.TempDir
    static java.nio.file.Path directory;

    private static Identities identities;

    private static synchronized Identities identities() {
        if (identities == null) {
            identities = Identities.in(directory);
        }
        return identities;
    }

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add("asf.service-key-file", () -> identities().keyFile(dev.asf.platform.security.ServiceName.CONTROL_PLANE).toString());
        registry.add("asf.service-public-keys-dir", () -> identities().publicKeys().toString());
        registry.add("asf.users-file", () -> identities().users().toString());
        registry.add("asf.workflows-dir", () -> TwoStageWorkflows.in(directory));
    }

    @Autowired
    private ReviewRepository reviews;

    @Test
    void readsBackWhatWasStored() {
        var first = request(1, Optional.empty());
        assertThat(reviews.insertUnlessInProgress(first)).isEmpty();
        reviews.update(first.workItemId(), r -> r.imported(imported()), () -> {});
        reviews.update(
                first.workItemId(),
                r -> r.assess(List.of(new PullRequestReview.RoleReport(
                        "reviewer",
                        List.of(new PullRequestReview.NewFinding("low", "c", "A", 3, "p", "q")),
                        Set.of()))),
                () -> {});
        reviews.update(first.workItemId(), r -> r.posted(new RunId(UUID.randomUUID()), "url"), () -> {});

        var stored = reviews.find(first.workItemId()).orElseThrow();
        assertThat(stored.imported()).isEqualTo(imported());
        assertThat(stored.reviewUrl()).isEqualTo("url");
        assertThat(stored.createdAt()).isEqualTo(first.createdAt());
        assertThat(stored.findings()).hasSize(1).first().satisfies(f -> assertThat(f.line()).isEqualTo(3));

        // The next review of the pull request starts from what this one left open.
        var next = request(1, reviews.findLastPosted("acme/pr", 1));
        assertThat(reviews.insertUnlessInProgress(next)).isEmpty();
        var nextStored = reviews.find(next.workItemId()).orElseThrow();
        assertThat(nextStored.earlier()).extracting(f -> f.problem()).containsExactly("p");
        assertThat(nextStored.firstFindingId()).isEqualTo(2);
    }

    @Test
    void twoReviewsOfOnePullRequestAtOnceAreNotBothStored() throws Exception {
        var first = request(2, Optional.empty());
        var second = request(2, Optional.empty());
        var go = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var one = pool.submit(() -> {
                go.await();
                return reviews.insertUnlessInProgress(first);
            });
            var two = pool.submit(() -> {
                go.await();
                return reviews.insertUnlessInProgress(second);
            });
            go.countDown();
            assertThat(List.of(one.get(), two.get())).filteredOn(Optional::isEmpty).hasSize(1);
        }

        var winner = reviews.findInProgress("acme/pr", 2).orElseThrow();
        reviews.update(winner, PullRequestReview::withdraw, () -> {});
        assertThat(reviews.insertUnlessInProgress(request(2, Optional.empty()))).isEmpty();
    }

    private static ImportedPullRequest imported() {
        return new ImportedPullRequest("head", "base", "title", null, "author");
    }

    private static PullRequestReview request(int number, Optional<PullRequestReview> previous) {
        return PullRequestReview.request(
                new WorkItemId(UUID.randomUUID()), "pr", "acme/pr", number, "u", previous.orElse(null),
                Instant.now().truncatedTo(ChronoUnit.MICROS));
    }
}
