package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.execution.api.SandboxApi;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.core.BriefRule;
import dev.asf.workmanagement.core.CampaignStates;
import dev.asf.workmanagement.core.ConfiguredRepositories;
import dev.asf.workmanagement.core.OpenWork;
import dev.asf.workmanagement.core.application.advancecampaigns.AdvanceCampaignsCommand;
import dev.asf.workmanagement.core.application.advancecampaigns.AdvanceCampaignsCommandHandler;
import dev.asf.workmanagement.core.domain.model.Campaign;
import dev.asf.workmanagement.core.domain.model.CampaignLimits;
import dev.asf.workmanagement.core.domain.model.CampaignMember;
import dev.asf.workmanagement.core.domain.model.CampaignStatus;
import dev.asf.workmanagement.core.domain.model.RepositorySearchState;
import dev.asf.workmanagement.core.domain.model.SearchCriterion;
import dev.asf.workmanagement.core.domain.model.SearchMatch;
import dev.asf.workmanagement.core.domain.model.SearchState;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import dev.asf.workmanagement.core.domain.port.OpenWorkList;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.domain.model.CampaignLink;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;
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

/** What the factory keeps about campaigns, in the database. */
@SpringBootTest(properties = {
    "asf.outbox.poll-interval=PT1H",
    "asf.campaigns.interval=PT1H",
    "asf.campaigns.search-interval=PT1H",
    "asf.agents-dir=../config/agents",
    "asf.policies-dir=../config/policies",
    "asf.quality-file=../config/quality.yaml"
})
class CampaignPersistenceTest {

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
    private JdbcClient jdbc;

    @Autowired
    private CampaignRepository campaigns;

    @Autowired
    private CampaignStates states;

    @Autowired
    private Projects projects;

    @Autowired
    private BriefRule briefRule;

    @Autowired
    private OpenWorkList openWork;

    @Test
    void aWorkItemKeepsItsCampaign() {
        var link = new CampaignLink(UUID.randomUUID(), true);
        var id = new WorkItemId(UUID.randomUUID());
        var intent = Intent.createNew("campaign", "operator", "demo", "Update the library", Instant.now());
        workItems.create(
                intent, WorkItem.createForCampaign(id, intent, "default", new WorkflowRef("simple", "2.0.0"), link));

        assertThat(workItems.find(id).orElseThrow().campaign()).isEqualTo(link);

        workItems.update(id, workItem -> workItem.cancel("operator"));
        assertThat(workItems.find(id).orElseThrow().campaign()).isEqualTo(link);

        // As rows from before the columns have it.
        jdbc.sql("update work_management.work_item set campaign = null, from_brief = null where id = ?")
                .param(id.value())
                .update();
        assertThat(workItems.find(id).orElseThrow().campaign()).isNull();
    }

    private static final SandboxApi SANDBOXES = (SandboxApi) java.lang.reflect.Proxy.newProxyInstance(
            SandboxApi.class.getClassLoader(), new Class<?>[] {SandboxApi.class},
            (_, _, _) -> List.of("alpha", "beta"));

    private static final ChangeDeliveryApi DELIVERY = (ChangeDeliveryApi) java.lang.reflect.Proxy.newProxyInstance(
            ChangeDeliveryApi.class.getClassLoader(), new Class<?>[] {ChangeDeliveryApi.class},
            (_, _, _) -> true);

    private Campaign started(String instructions) {
        var campaign = Campaign.create(
                UUID.randomUUID(),
                new Campaign.Description(
                        "Update the logging library", instructions, List.of("It is updated"),
                        new SearchCriterion.Text("needle", List.of("*.java")), new Campaign.RequestedLimits(null, null, null),
                        new BigDecimal("12.5"), null),
                new CampaignLimits(3, 10, 30),
                List.of(CampaignMember.of("alpha", true), CampaignMember.of("beta", true)),
                "operator",
                Instant.now());
        campaign.record(campaign.repository("alpha").searched(new RepositorySearchState(
                SearchState.FOUND, null, List.of(new SearchMatch("A.java", "", "")), false, null, 1, null)));
        campaigns.locked(() -> {
            campaigns.save(campaign);
            return null;
        });
        var choosing = campaigns.find(campaign.id()).orElseThrow();
        choosing.choose(Set.of("alpha", "beta"), Set.of("alpha", "beta"));
        choosing.start("operator", Instant.now());
        campaigns.locked(() -> {
            campaigns.save(choosing);
            return null;
        });
        return choosing;
    }

    @Test
    void aCampaignIsReadBackAsStored() {
        var campaign = started("Move off the old one");

        var stored = campaigns.find(campaign.id()).orElseThrow();

        assertThat(stored.brief()).isEqualTo(campaign.brief());
        assertThat(stored.criterion()).isEqualTo(campaign.criterion());
        assertThat(stored.budgetUsd()).isEqualByComparingTo("12.5");
        assertThat(stored.status()).isEqualTo(CampaignStatus.RUNNING);
        assertThat(stored.repositories()).isEqualTo(campaign.repositories());
        assertThat(campaigns.findApproved(campaign.id()).orElseThrow().approvedBy()).isEqualTo("operator");
        campaigns.locked(() -> {
            var ended = campaigns.find(campaign.id()).orElseThrow();
            ended.end("operator", false);
            campaigns.save(ended);
            return null;
        });
    }

    @Test
    void twoSweepsAtOnceStartEachTargetOnce() throws Exception {
        var campaign = started("Do it once");
        var handler = new AdvanceCampaignsCommandHandler(
                campaigns, states, workItems, projects, new ConfiguredRepositories(SANDBOXES, DELIVERY), briefRule,
                Clock.systemUTC());
        var together = new CountDownLatch(1);
        try (var threads = Executors.newFixedThreadPool(2)) {
            var sweeps = List.of(1, 2).stream()
                    .map(_ -> threads.submit(() -> {
                        together.await();
                        return (Integer) handler.handle(new AdvanceCampaignsCommand()).getResponse();
                    }))
                    .toList();
            together.countDown();
            assertThat(sweeps.get(0).get() + sweeps.get(1).get()).isEqualTo(2);
        }

        var stored = campaigns.find(campaign.id()).orElseThrow();
        assertThat(stored.repositories()).allMatch(member -> member.workItem() != null);
        assertThat(jdbc.sql("select count(*) from work_management.work_item where campaign = ?")
                        .param(campaign.id())
                        .query(Integer.class)
                        .single())
                .isEqualTo(2);

        // What asks for the same is found by the title and instructions, not by the words of the factory.
        var texts = openWork.of("alpha", Optional.empty()).stream().map(OpenWork::text).toList();
        assertThat(texts).contains("Update the logging library\n\nDo it once");
        campaigns.locked(() -> {
            var ended = campaigns.find(campaign.id()).orElseThrow();
            ended.end("operator", false);
            campaigns.save(ended);
            return null;
        });
    }
}
