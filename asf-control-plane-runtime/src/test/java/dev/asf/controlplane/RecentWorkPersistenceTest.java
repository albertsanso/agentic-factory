package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.agentexecution.api.RunCosts;
import dev.asf.governance.api.RecordedRisks;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.RecentWork;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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

/** What the comparison of a draft with recent work reads from three contexts, in the database. */
@SpringBootTest(properties = {
    "asf.outbox.poll-interval=PT1H",
    "asf.agents-dir=../config/agents",
    "asf.policies-dir=../config/policies",
    "asf.quality-file=../config/quality.yaml"
})
class RecentWorkPersistenceTest {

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
    private RecentWork work;

    @Autowired
    private RecordedRisks risks;

    @Autowired
    private RunCosts costs;

    @Autowired
    private JdbcClient jdbc;

    private final Instant now = Instant.now();

    @Test
    void namesTheWorkOfTheWorkflowThatEndedLatelyTheLastFirst() {
        var older = item("listed", "1.0.0", "WorkItemDone", Duration.ofDays(2));
        var newer = item("listed", "2.0.1000", "WorkItemCancelled", Duration.ofDays(1));
        item("other", "1.0.0", "WorkItemDone", Duration.ofDays(1));
        item("listed", "1.0.0", "WorkItemBlocked", Duration.ofDays(1));
        item("listed", "1.0.0", "WorkItemDone", Duration.ofDays(91));

        assertThat(work.ended("listed", now.minus(Duration.ofDays(90)), 100)).containsExactly(newer, older);
    }

    @Test
    void takesNoMoreThanAsked() {
        var ids = new ArrayList<WorkItemId>();
        for (int i = 0; i < 105; i++) {
            ids.add(item("crowded", "1.0.0", "WorkItemDone", Duration.ofMinutes(i)));
        }

        assertThat(work.ended("crowded", now.minus(Duration.ofDays(90)), 100)).isEqualTo(ids.subList(0, 100));
    }

    @Test
    void readsTheLatestAssessmentOfEach() {
        var id = new WorkItemId(UUID.randomUUID());
        assessed(id, 1, "code-owner", Duration.ofDays(2));
        assessed(id, 3, "code-owner,security", Duration.ofDays(1));
        var unassessed = new WorkItemId(UUID.randomUUID());
        var beforePolicies = new WorkItemId(UUID.randomUUID());
        assessment(beforePolicies, 2, null, null, Duration.ofDays(1));

        assertThat(risks.of(List.of(id, unassessed, beforePolicies)))
                .isEqualTo(Map.of(id, new RecordedRisks.Recorded(new RiskTier(3), List.of("code-owner", "security"))));
        assertThat(risks.of(List.of())).isEmpty();
    }

    @Test
    void addsUpTheCostOfEachAgentAndSaysWhereAPriceIsMissing() {
        var id = new WorkItemId(UUID.randomUUID());
        run(id.value(), "coder", "1.25");
        run(id.value(), "coder", "0.75");
        run(id.value(), "tester", null);
        // A replay has its own ID for a work item, so it belongs to none.
        run(UUID.randomUUID(), "coder", "9");
        var none = new WorkItemId(UUID.randomUUID());

        var found = costs.byRole(List.of(id, none));

        assertThat(found).containsOnlyKeys(id);
        assertThat(found.get(id).get("coder").costUsd()).isEqualByComparingTo(new BigDecimal("2"));
        assertThat(found.get(id).get("coder").complete()).isTrue();
        assertThat(found.get(id).get("tester").complete()).isFalse();
        assertThat(costs.byRole(List.of())).isEmpty();
    }

    // ---- helpers

    private WorkItemId item(String workflow, String version, String ended, Duration ago) {
        var id = UUID.randomUUID();
        var intent = UUID.randomUUID();
        jdbc.sql("""
                        insert into work_management.intent (id, channel, requester, text, received_at, repository)
                        values (?, 'API', 'ann', 'Do it', now(), 'demo')""")
                .param(intent)
                .update();
        jdbc.sql("""
                        insert into work_management.work_item
                            (id, intent_id, description, status, workflow_name, workflow_version, repository)
                        values (?, ?, 'Do it', 'DONE', ?, ?, 'demo')""")
                .params(id, intent, workflow, version)
                .update();
        jdbc.sql("""
                        insert into governance.audit_entry (event_id, recorded_at, type, work_item_id, detail)
                        values (?, ?, ?, ?, '{}')""")
                .params(UUID.randomUUID(), Timestamp.from(now.minus(ago)), ended, id)
                .update();
        return new WorkItemId(id);
    }

    private void assessed(WorkItemId id, int tier, String roles, Duration ago) {
        assessment(id, tier, "1.1.0", roles, ago);
    }

    private void assessment(WorkItemId id, int tier, String policy, String roles, Duration ago) {
        jdbc.sql("""
                        insert into governance.risk_assessment
                            (run_id, work_item_id, assessed_at, risk, policy_version, required_roles)
                        values (?, ?, ?, ?, ?, ?)""")
                .params(
                        UUID.randomUUID(), id.value(), Timestamp.from(now.minus(ago)),
                        "{\"tier\":{\"level\":%d},\"reasons\":[],\"files\":[]}".formatted(tier), policy, roles)
                .update();
    }

    private void run(UUID workItem, String role, String cost) {
        var run = UUID.randomUUID();
        jdbc.sql("""
                        insert into agent_execution.run
                            (id, work_item_id, stage, agent_role, instructions, status, repository, agent_version,
                             requested_at)
                        values (?, ?, 'implement', ?, 'Do it', 'SUCCEEDED', 'demo', '1.0.0', now())""")
                .params(run, workItem, role)
                .update();
        var call = UUID.randomUUID();
        jdbc.sql("insert into agent_execution.model_call (id, run_id, answered_at) values (?, ?, now())")
                .params(call, run)
                .update();
        jdbc.sql("""
                        insert into agent_execution.model_usage (call_id, position, model, input_tokens,
                            cache_write_5m_tokens, cache_write_1h_tokens, cache_read_tokens, output_tokens, cost_usd)
                        values (?, 0, 'm', 1, 0, 0, 0, 1, cast(? as numeric))""")
                .params(call, cost)
                .update();
    }
}
