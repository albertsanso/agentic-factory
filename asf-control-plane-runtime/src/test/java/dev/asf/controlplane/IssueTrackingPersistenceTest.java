package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.issuetracking.core.domain.model.CommentKind;
import dev.asf.issuetracking.core.domain.model.TrackedIssue;
import dev.asf.issuetracking.core.domain.model.TrackerAccount;
import dev.asf.issuetracking.core.domain.port.TrackedIssueRepository;
import dev.asf.issuetracking.core.domain.port.TrackedIssueRepository.Look;
import dev.asf.platform.kernel.WorkItemId;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The tracked issues in the database. */
@SpringBootTest(properties = {
    "asf.outbox.poll-interval=PT1H",
    "asf.agents-dir=../config/agents",
    "asf.policies-dir=../config/policies",
    "asf.quality-file=../config/quality.yaml"
})
class IssueTrackingPersistenceTest {

    private static final TrackerAccount ANN = new TrackerAccount("ann-gh", 1);
    private static final Instant AT = Instant.parse("2026-01-02T03:04:05Z");

    @TestConfiguration
    static class Database {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:17-alpine");
        }
    }

    @TempDir
    static Path directory;

    private static Identities identities;

    private static synchronized Identities identities() {
        if (identities == null) {
            identities = Identities.in(directory);
        }
        return identities;
    }

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add(
                "asf.service-key-file",
                () -> identities().keyFile(dev.asf.platform.security.ServiceName.CONTROL_PLANE).toString());
        registry.add("asf.service-public-keys-dir", () -> identities().publicKeys().toString());
        registry.add("asf.users-file", () -> identities().users().toString());
        registry.add("asf.workflows-dir", () -> TwoStageWorkflows.in(directory));
    }

    @Autowired
    private TrackedIssueRepository issues;

    private static TrackedIssue waiting(String label, int number) {
        return TrackedIssue.waiting(label, "stored", number, ANN, AT, "ann");
    }

    @Test
    void theSameLabelTwiceAtOnceMakesOneRow() throws Exception {
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> issues.create(waiting("twice", 1)));
            var second = executor.submit(() -> issues.create(waiting("twice", 1)));
            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(true, false);
        }
    }

    @Test
    void anIssueHasOneOpenRowAndANewOneAfterTheEnd() {
        assertThat(issues.create(waiting("open-1", 2))).isTrue();
        assertThat(issues.create(waiting("open-2", 2))).isFalse();
        var work = new WorkItemId(UUID.randomUUID());
        var similar = new WorkItemId(UUID.randomUUID());
        issues.update("open-1", row -> {
            row.start(work, List.of(similar));
            var comment = row.add(CommentKind.QUESTION, "q", "Which one?");
            row.sent(comment.id(), 42, "digest");
        });

        assertThat(issues.findOpen("stored", 2)).get().satisfies(row -> {
            assertThat(row.workItem()).isEqualTo(work);
            assertThat(row.similar()).containsExactly(similar);
            assertThat(row.account()).isEqualTo(ANN);
            assertThat(row.labelledAt()).isEqualTo(AT);
            assertThat(row.comments()).singleElement().satisfies(comment -> {
                assertThat(comment.externalId()).isEqualTo(42L);
                assertThat(comment.quoted()).isEqualTo("Which one?");
            });
        });

        issues.update("open-1", TrackedIssue::end);
        assertThat(issues.create(waiting("open-3", 2))).isTrue();
        assertThat(issues.findUnfinished()).extracting(TrackedIssue::label).contains("open-3").doesNotContain("open-1");
    }

    @Test
    void theFirstLookOfARepositoryWithoutTheSettingIsForgotten() {
        var kept = new Look("kept", "factory");
        var removed = new Look("removed", "factory");
        issues.firstLook(kept, AT);
        issues.firstLook(removed, AT);
        assertThat(issues.firstLook(kept, AT.plusSeconds(10))).isEqualTo(AT);

        issues.forgetFirstLooks(Set.of(kept));

        assertThat(issues.firstLook(kept, AT.plusSeconds(20))).isEqualTo(AT);
        assertThat(issues.firstLook(removed, AT.plusSeconds(20))).isEqualTo(AT.plusSeconds(20));
    }
}
