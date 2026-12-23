package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.governance.core.domain.model.ActorSource;
import dev.asf.governance.core.domain.model.AuditEntry;
import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.port.AuditEntryRepository;
import dev.asf.governance.core.domain.port.PolicyRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The journal keeps the order of writing, and refuses to be changed. */
class AuditJournalTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    private static final WorkItemId WORK_ITEM = new WorkItemId(new UUID(0, 7));

    @TempDir
    static Path identities;

    @BeforeAll
    static void startDatabase() {
        POSTGRES.start();
    }

    @AfterAll
    static void stopDatabase() {
        POSTGRES.stop();
    }

    @Test
    void entriesComeBackInOrderAndCannotBeChanged() {
        try (var context = new SpringApplicationBuilder(ControlPlaneApplication.class)
                .run(Identities.in(identities).and(
                        "--server.port=0",
                        "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                        "--spring.datasource.username=" + POSTGRES.getUsername(),
                        "--spring.datasource.password=" + POSTGRES.getPassword(),
                        "--asf.workflows-dir=../config/workflows",
                        "--asf.agents-dir=../config/agents",
                        "--asf.artifact-types-dir=../config/artifact-types",
                        "--asf.policies-dir=../config/policies",
                        "--asf.quality-file=../config/quality.yaml"))) {
            var journal = context.getBean(AuditEntryRepository.class);
            var transaction = context.getBean(TransactionTemplate.class);
            var jdbc = context.getBean(JdbcClient.class);

            // Outside a transaction an entry could outlive the action that it records.
            assertThatThrownBy(() -> journal.append(entry("IntentReceived")))
                    .isInstanceOf(RuntimeException.class);

            var first = entry("IntentReceived");
            transaction.executeWithoutResult(_ -> {
                assertThat(journal.append(first)).isTrue();
                assertThat(journal.append(entry("StageRequested"))).isTrue();
                assertThat(journal.append(entry("GateDecided"))).isTrue();
                // The same event is written once.
                assertThat(journal.append(first)).isFalse();
            });

            var all = journal.ofWorkItem(WORK_ITEM);
            assertThat(all).extracting(stored -> stored.entry().type())
                    .containsExactly("IntentReceived", "StageRequested", "GateDecided");
            assertThat(all).extracting(stored -> stored.seq()).isSorted();
            assertThat(all.getFirst().entry().actor()).isEqualTo("ann");
            assertThat(all.getFirst().entry().actorSource()).isEqualTo(ActorSource.API);

            var page = journal.read(WORK_ITEM, all.getFirst().seq(), 1);
            assertThat(page).extracting(stored -> stored.entry().type()).containsExactly("StageRequested");

            assertThatThrownBy(() -> jdbc.sql("update governance.audit_entry set actor = 'eve'").update())
                    .hasMessageContaining("cannot be changed or deleted");
            assertThatThrownBy(() -> jdbc.sql("delete from governance.audit_entry").update())
                    .hasMessageContaining("cannot be changed or deleted");
            assertThatThrownBy(() -> jdbc.sql("truncate governance.audit_entry").update())
                    .hasMessageContaining("cannot be changed or deleted");

            assertThat(journal.ofWorkItem(WORK_ITEM)).hasSize(3);
            assertThat(jdbc.sql("select count(*) from governance.audit_entry where actor = 'ann'")
                            .query(Long.class)
                            .single())
                    .isEqualTo(3);
        }
    }

    @Test
    void anActivationOfAPolicyLeavesItsVersionsAndThePersonAndNotTheReason() {
        try (var context = new SpringApplicationBuilder(ControlPlaneApplication.class)
                .run(Identities.in(identities).and(
                        "--server.port=0",
                        "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                        "--spring.datasource.username=" + POSTGRES.getUsername(),
                        "--spring.datasource.password=" + POSTGRES.getPassword(),
                        "--asf.workflows-dir=../config/workflows",
                        "--asf.agents-dir=../config/agents",
                        "--asf.artifact-types-dir=../config/artifact-types",
                        "--asf.policies-dir=../config/policies",
                        "--asf.quality-file=../config/quality.yaml"))) {
            var policies = context.getBean(PolicyRepository.class);
            var latest = policies.latestActivation().orElseThrow();
            var next = PolicyVersion.parse("1.99.0");
            var active = policies.active().orElseThrow().policy();
            policies.add(
                    List.of(new Policy(next, active.rules(), active.approvals(), active.examples())), Instant.now());

            assertThat(policies.add(latest.followedBy(next, "guard", "SECRET reason", Instant.now()))).isTrue();

            var stored = context.getBean(JdbcClient.class)
                    .sql("select * from governance.audit_entry where type = 'PolicyActivated' order by seq desc limit 1")
                    .query()
                    .singleRow();
            assertThat(stored.get("actor")).isEqualTo("guard");
            assertThat(stored.get("actor_source")).isEqualTo("API");
            assertThat(stored.get("detail").toString())
                    .contains("\"version\":\"1.99.0\"", "\"previous\":\"" + latest.version() + "\"");
            assertThat(stored.toString()).doesNotContain("SECRET");
        }
    }

    private static AuditEntry entry(String type) {
        return AuditEntry.record(
                UUID.randomUUID(), Instant.parse("2026-12-19T10:00:00Z"), type, WORK_ITEM, null, "ann", ActorSource.API, java.util.Map.of("k", "v"));
    }
}
