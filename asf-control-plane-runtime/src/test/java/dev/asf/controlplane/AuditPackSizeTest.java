package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.core.AuditPackComposer;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseContents;
import dev.asf.changedelivery.core.domain.model.ReleaseItem;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.port.AuditPackRepository;
import dev.asf.governance.api.ProvenanceRecords;
import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.knowledge.api.NewArtifact;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.quality.api.VerificationRecords;
import dev.asf.workmanagement.api.ReleaseTraces;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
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

/** The time and size of an audit pack of 100 work items with 10 runs each, whose figures the README names. */
@SpringBootTest(properties = {
    "asf.outbox.poll-interval=PT1H",
    "asf.agents-dir=../config/agents",
    "asf.policies-dir=../config/policies",
    "asf.quality-file=../config/quality.yaml"
})
class AuditPackSizeTest {

    private static final int WORK_ITEMS = 100;
    private static final int RUNS = 10;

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
    private WorkItemRepository repository;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private ArtifactStore artifacts;

    @Autowired
    private ProvenanceRecords provenance;

    @Autowired
    private VerificationRecords verifications;

    @Autowired
    private StageResults results;

    @Autowired
    private ReleaseTraces traces;

    @Autowired
    private WorkItemApi workItems;

    @Autowired
    private AuditPackRepository packs;

    @Test
    void isWrittenWithinAMinuteAndReadOneFileAtATime() {
        var ids = new ArrayList<WorkItemId>();
        for (var i = 0; i < WORK_ITEMS; i++) {
            var intent = Intent.createNew("api", "ann", "demo", "Change number " + i, Instant.now());
            var work = WorkItem.createNew(intent, "default", new WorkflowRef("simple", "2.0.0"));
            repository.create(intent, work);
            var id = work.id();
            ids.add(id);
            runs(id);
        }
        var contents = new ReleaseContents(
                ids.stream()
                        .map(id -> new ReleaseContents.Work(id, 1, "https://pr/1", List.of("bbb")))
                        .toList(),
                List.of(), List.of());
        var release = Release.createExisting(
                "default", 1, "1.0", ReleaseState.DRAFT, 1, "ann", Instant.now(),
                List.of(ReleaseRange.unread("demo", "acme/demo", "aaa", null).read("aaa", "bbb", contents)),
                List.of(), false, null, List.of());
        var items = ids.stream()
                .map(id -> new ReleaseItem(id, "A change", null, null, List.of()))
                .toList();

        var started = Instant.now();
        var pack = new AuditPackComposer(provenance, verifications, results, traces, workItems)
                .compose(release, items, new WorkflowRef("simple", "2.0.0"));
        packs.add(pack.id(), "default", 1, pack.files());
        var written = Duration.between(started, Instant.now());

        var names = packs.names(pack.id());
        var bytes = 0L;
        for (var name : names) {
            bytes += packs.read(pack.id(), name).orElseThrow().length;
        }
        System.out.printf("Audit pack: %d files, %d bytes, written in %s%n", names.size(), bytes, written);
        assertThat(written).isLessThan(Duration.ofMinutes(1));
        assertThat(names).hasSize(2 * WORK_ITEMS + 6);
    }

    /** Ten runs, each with ten model calls, twenty tool calls and a report of 4 KB. */
    private void runs(WorkItemId id) {
        var report = ("{\"output\":\"" + "A line of the report. ".repeat(180) + "\",\"defectsFound\":false}")
                .getBytes(StandardCharsets.UTF_8);
        var roles = List.of("coder", "tester", "reviewer", "security");
        for (var i = 0; i < RUNS; i++) {
            var run = UUID.randomUUID();
            var role = roles.get(i % roles.size());
            jdbc.sql("""
                            insert into agent_execution.run
                                (id, work_item_id, stage, agent_role, instructions, status, attempt, requested_at,
                                 agent_version, repository)
                            values (?, ?, ?, ?, 'x', 'SUCCEEDED', 1, now(), '1.0.0', 'demo')""")
                    .params(run, id.value(), role, role)
                    .update();
            jdbc.sql("""
                            insert into agent_execution.model_call (id, run_id, answered_at)
                            select gen_random_uuid(), ?, now() from generate_series(1, 10)""")
                    .param(run)
                    .update();
            jdbc.sql("""
                            insert into agent_execution.model_usage
                                (call_id, position, model, input_tokens, cache_write_5m_tokens,
                                 cache_write_1h_tokens, cache_read_tokens, output_tokens, cost_usd)
                            select id, 0, 'claude-opus-5-5', 1000, 0, 0, 0, 500, 0.01
                            from agent_execution.model_call where run_id = ?""")
                    .param(run)
                    .update();
            jdbc.sql("""
                            insert into agent_execution.tool_call
                                (id, run_id, attempt, tool, admitted_at, decision, arguments_size, arguments_sha256,
                                 outcome, result_sha256)
                            select gen_random_uuid(), ?, 1, 'read_file', now(), 'ALLOWED', 100, repeat('a', 64),
                                   'OK', repeat('b', 64)
                            from generate_series(1, 20)""")
                    .param(run)
                    .update();
            artifacts.store(new NewArtifact(
                    UUID.randomUUID(), id, role, "report", "1.0.0", new RunId(run), 1, Map.of("agentRole", role),
                    report));
        }
    }
}
