package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.IssueLink;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.OpenWorkList;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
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

/** The issue of an intent in the database. */
@SpringBootTest(properties = {
    "asf.outbox.poll-interval=PT1H",
    "asf.agents-dir=../config/agents",
    "asf.policies-dir=../config/policies",
    "asf.quality-file=../config/quality.yaml"
})
class IssuePersistenceTest {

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
    private WorkItemRepository workItems;

    @Autowired
    private OpenWorkList openWork;

    @Test
    void theIssueIsReadBackAndSimilarWorkComparesItsTextAlone() {
        var link = new IssueLink("https://github.com/acme/repo/issues/7", 7, "octo", Instant.parse("2026-01-02T03:04:05Z"));
        var intent = Intent.ofIssue(
                UUID.randomUUID(), "ann", "issue-repo", "Add it\n\nThe factory says more", "Add it\n\nPlease", link,
                Instant.parse("2026-01-02T03:05:00Z"));
        var id = new WorkItemId(UUID.randomUUID());
        workItems.create(intent, WorkItem.createForIssue(id, intent, "default", new WorkflowRef("simple", "2.0.0")));

        assertThat(workItems.findIssue(intent.id())).contains(link);
        assertThat(openWork.of("issue-repo", Optional.empty()))
                .singleElement()
                .satisfies(work -> assertThat(work.text()).isEqualTo("Add it\n\nPlease"));
    }

    @Test
    void anIntentFromElsewhereHasNoIssue() {
        var intent = Intent.createNew("api", "ann", "other-repo", "Add it", Instant.parse("2026-01-02T03:05:00Z"));
        workItems.create(intent, WorkItem.createNew(intent, "default", new WorkflowRef("simple", "2.0.0")));

        assertThat(workItems.findIssue(intent.id())).isEmpty();
    }
}
