package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.agentexecution.core.VersionChanges;
import dev.asf.agentexecution.core.VersionRejection;
import dev.asf.agentexecution.core.application.approveagentversion.ApproveAgentVersionCommand;
import dev.asf.agentexecution.core.application.declineagentversion.DeclineAgentVersionCommand;
import dev.asf.agentexecution.core.application.publishagentversion.PublishAgentVersionCommand;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.VersionApproval;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.agentexecution.core.domain.port.PublishedVersions;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** What the database promises about versions that people publish, also to two at once. */
@SpringBootTest(properties = {
    "asf.outbox.poll-interval=PT1H",
    "asf.agents-dir=../config/agents",
    "asf.policies-dir=../config/policies",
    "asf.quality-file=../config/quality.yaml"
})
class PublishedVersionPersistenceTest {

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
    private PublishedVersions versions;

    @Autowired
    private AgentVersionRepository repository;

    @Autowired
    private CommandBus commands;

    @Autowired
    private JdbcClient jdbc;

    @BeforeEach
    void onlyFolders() {
        jdbc.sql("delete from agent_execution.agent_version where base_version is not null").update();
        jdbc.sql("truncate platform.outbox").update();
    }

    @Test
    void keepsWhatAPersonPublishedAndWhatFoldersHold() {
        var response = commands.push(publication("You review briefly.", "ann"));

        var number = (AgentVersionNumber) response.getResponse();
        assertThat(number).hasToString("1.1.1000");
        var stored = versions.find("reviewer", number).orElseThrow();
        assertThat(stored.base()).hasToString("1.1.0");
        assertThat(stored.publishedBy()).isEqualTo("ann");
        assertThat(stored.publishReason()).isEqualTo("why");
        assertThat(stored.approval()).isEqualTo(VersionApproval.NOT_NEEDED);
        // The runs read the same row.
        assertThat(repository.find("reviewer", number)).contains(stored.version());
        assertThat(stored.version().prompt()).isEqualTo("You review briefly.");

        var folder = versions.find("reviewer", AgentVersionNumber.parse("1.1.0")).orElseThrow();
        assertThat(folder.base()).isNull();
        assertThat(folder.publishedBy()).isNull();
        assertThat(folder.publishedAt()).isNotNull();
        assertThat(folder.approval()).isEqualTo(VersionApproval.NOT_NEEDED);
        assertThat(stored.version().rules()).isEqualTo(folder.version().rules());
        assertThat(stored.version().changes()).isEqualTo(folder.version().changes());
        assertThat(versions.ofRole("reviewer")).extracting(one -> one.version().number().toString())
                .containsExactly("1.0.0", "1.1.0", "1.1.1000");
        assertThat(versions.all()).hasSize(repository.all().size());
        assertThat(events()).containsExactly("AgentVersionPublished");
    }

    @Test
    void twoAtOnceGetTwoNumbers() throws Exception {
        var answers = atOnce(publication("One.", "ann"), publication("Two.", "bob"));

        assertThat(answers).allMatch(DomainCommandResponse::isSuccess);
        assertThat(answers).extracting(answer -> answer.getResponse().toString())
                .containsExactlyInAnyOrder("1.1.1000", "1.1.1001");
        assertThat(events()).containsExactly("AgentVersionPublished", "AgentVersionPublished");
    }

    @Test
    void theSameRequestTwiceAtOnceStoresOneVersion() throws Exception {
        var answers = atOnce(publication("One.", "ann"), publication("One.", "ann"));

        assertThat(answers).filteredOn(DomainCommandResponse::isSuccess).hasSize(1);
        assertThat(answers).filteredOn(answer -> !answer.isSuccess()).singleElement().satisfies(answer -> assertThat(
                        answer.getResponse())
                .isEqualTo(new VersionRejection.Refused("reviewer@1.1.1000 is the same: nothing differs from it")));
        assertThat(events()).containsExactly("AgentVersionPublished");
    }

    @Test
    void ofAnApprovalAndADeclineAtOnceOneIsRefused() throws Exception {
        // As often as it takes for both orders to be likely.
        for (int i = 0; i < 5; i++) {
            onlyFolders();
            var number = commands.push(new PublishAgentVersionCommand(
                            "reviewer", "1.1.0", tools("read_file", "write_file"), "ann", "why"))
                    .getResponse()
                    .toString();

            var answers = atOnce(
                    new ApproveAgentVersionCommand("reviewer", number, "bob"),
                    new DeclineAgentVersionCommand("reviewer", number, "cid", "No"));

            assertThat(answers).filteredOn(DomainCommandResponse::isSuccess).hasSize(1);
            var approved = answers.getFirst().isSuccess();
            var stored = versions.find("reviewer", AgentVersionNumber.parse(number)).orElseThrow();
            assertThat(stored.approval()).isEqualTo(approved ? VersionApproval.APPROVED : VersionApproval.DECLINED);
            assertThat(stored.decidedBy()).isEqualTo(approved ? "bob" : "cid");
            assertThat(stored.declineReason()).isEqualTo(approved ? null : "No");
            assertThat(answers.get(approved ? 1 : 0).getResponse()).isEqualTo(new VersionRejection.Refused(
                    approved
                            ? "reviewer@1.1.1000 was approved by bob already"
                            : "reviewer@1.1.1000 was declined by cid already"));
            assertThat(events()).containsExactly(
                    "AgentVersionPublished", approved ? "AgentVersionApproved" : "AgentVersionDeclined");
        }
    }

    private List<DomainCommandResponse> atOnce(
            org.albertsanso.commons.command.DomainCommand first, org.albertsanso.commons.command.DomainCommand second)
            throws Exception {
        var both = new CyclicBarrier(2);
        try (var threads = Executors.newFixedThreadPool(2)) {
            var started = List.of(first, second).stream()
                    .map(command -> threads.submit((Callable<DomainCommandResponse>) () -> {
                        both.await();
                        return commands.push(command);
                    }))
                    .toList();
            return List.of(started.getFirst().get(), started.getLast().get());
        }
    }

    private static PublishAgentVersionCommand publication(String prompt, String actor) {
        return new PublishAgentVersionCommand(
                "reviewer", "1.1.0", new VersionChanges(prompt, null, null, null, null, null), actor, "why");
    }

    private static VersionChanges tools(String... tools) {
        return new VersionChanges(null, null, null, List.of(tools), null, null);
    }

    private List<String> events() {
        return jdbc.sql("select type from platform.outbox where type like 'Agent%' order by id")
                .query(String.class)
                .list();
    }
}
