package dev.asf.controlplane;

import dev.asf.changedelivery.api.PullRequestMerged;
import dev.asf.changedelivery.core.domain.model.MergeState;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.governance.core.MergeRefusedException;
import dev.asf.governance.core.domain.model.AutomaticMergeSwitch;
import dev.asf.governance.core.domain.model.MergeSample;
import dev.asf.governance.core.domain.model.MergeSampleState;
import dev.asf.governance.core.domain.port.AutomaticMergeSwitchRepository;
import dev.asf.governance.core.domain.port.MergeSampleRepository;
import dev.asf.governance.persistence.mergesample.MergeSampleRepositoryJdbc;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** What the database promises about the switch and the reviews of automatic merges. */
class MergePersistenceTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    private static final Instant NOW = Instant.parse("2026-12-23T10:00:00Z");

    @TempDir
    static Path identities;

    private static ConfigurableApplicationContext context;

    @BeforeAll
    static void start() {
        POSTGRES.start();
        context = new SpringApplicationBuilder(ControlPlaneApplication.class)
                .run(Identities.in(identities).and(
                        "--server.port=0",
                        "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                        "--spring.datasource.username=" + POSTGRES.getUsername(),
                        "--spring.datasource.password=" + POSTGRES.getPassword(),
                        "--asf.workflows-dir=../config/workflows",
                        "--asf.agents-dir=../config/agents",
                        "--asf.artifact-types-dir=../config/artifact-types",
                        "--asf.policies-dir=../config/policies",
                        "--asf.quality-file=../config/quality.yaml"));
    }

    @AfterAll
    static void stop() {
        context.close();
        POSTGRES.stop();
    }

    @Test
    void ofTwoChangesOfTheSwitchAtOnceOneIsRefused() throws Exception {
        var switches = context.getBean(AutomaticMergeSwitchRepository.class);
        var next = switches.latest().map(AutomaticMergeSwitch::sequence).orElse(0) + 1;
        var together = new CyclicBarrier(2);
        Callable<Boolean> stop = () -> {
            var change = AutomaticMergeSwitch.stop(next, "olga", NOW);
            together.await();
            return switches.add(change);
        };

        try (var threads = Executors.newFixedThreadPool(2)) {
            var one = threads.submit(stop);
            var other = threads.submit(stop);
            assertThat(List.of(one.get(), other.get())).containsExactlyInAnyOrder(true, false);
        }

        var stopped = switches.latest().orElseThrow();
        assertThat(stopped.stopped()).isTrue();
        assertThat(switches.add(stopped.lift("olga", "Fixed", NOW))).isTrue();
        assertThat(switches.latest().orElseThrow().reason()).isEqualTo("Fixed");
    }

    @Test
    void aMergeIsDrawnOnceAndDecidedOnce() throws Exception {
        var samples = context.getBean(MergeSampleRepository.class);
        var id = new WorkItemId(UUID.randomUUID());
        samples.insertIfAbsent(MergeSample.draw(id, "shop", "ann", "abc", NOW, true));
        samples.insertIfAbsent(MergeSample.draw(id, "shop", "ann", "def", NOW, false));

        assertThat(samples.find(id).orElseThrow().mergeCommit()).isEqualTo("abc");
        assertThat(samples.countWaiting("shop")).isEqualTo(1);

        var together = new CyclicBarrier(2);
        Callable<Boolean> decide = () -> {
            together.await();
            try {
                return samples.update(
                        id, sample -> sample.review("bob", Set.of("code-owner"), "abc", false, null, NOW));
            } catch (MergeRefusedException e) {
                return false;
            }
        };
        try (var threads = Executors.newFixedThreadPool(2)) {
            var one = threads.submit(decide);
            var other = threads.submit(decide);
            assertThat(List.of(one.get(), other.get())).containsExactlyInAnyOrder(true, false);
        }

        assertThat(samples.find(id).orElseThrow().state()).isEqualTo(MergeSampleState.PASSED);
        assertThat(samples.countWaiting("shop")).isZero();
    }

    @Test
    void aChangeSetAndAMergeEventFromBeforeCanStillBeRead() {
        var id = new WorkItemId(UUID.randomUUID());
        context.getBean(JdbcClient.class)
                .sql("""
                        insert into change_delivery.change_set
                            (work_item_id, run_id, repository, branch, status, created_at)
                        values (?, ?, 'demo', 'asf/x', 'MERGED', now())""")
                .params(id.value(), UUID.randomUUID())
                .update();

        var changeSet = context.getBean(ChangeSetRepository.class).find(id).orElseThrow();
        var event = JsonMapper.shared().readValue(
                "{\"workItemId\":{\"value\":\"" + id.value() + "\"},\"mergeCommit\":\"abc\",\"mergedBy\":\"alice\"}",
                PullRequestMerged.class);

        assertThat(changeSet.merging()).isEqualTo(MergeState.NONE);
        assertThat(event.byTheFactory()).isFalse();
        assertThat(event.grounds()).isNull();
        assertThat(event.mergedBy()).isEqualTo("alice");
    }

    @Test
    void theReviewsOfManyWorkItemsTakeOneStatement() {
        var ids = new ArrayList<WorkItemId>();
        var stored = context.getBean(MergeSampleRepository.class);
        for (int i = 0; i < 3; i++) {
            ids.add(new WorkItemId(UUID.randomUUID()));
            stored.insertIfAbsent(MergeSample.draw(ids.get(i), "many", "ann", "abc", NOW, false));
        }
        ids.add(new WorkItemId(UUID.randomUUID()));
        var jdbc = context.getBean(JdbcClient.class);
        var statements = new ArrayList<String>();
        var counting = (JdbcClient) Proxy.newProxyInstance(
                JdbcClient.class.getClassLoader(), new Class<?>[] {JdbcClient.class}, (_, method, arguments) -> {
                    statements.add((String) arguments[0]);
                    return method.invoke(jdbc, arguments);
                });

        var found = new MergeSampleRepositoryJdbc(counting, context.getBean(Outbox.class)).findAll(ids);

        assertThat(found).hasSize(3);
        assertThat(statements).hasSize(1);
    }
}
