package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.agentexecution.core.CanaryComparison;
import dev.asf.agentexecution.core.application.findcanarycomparison.FindCanaryComparisonQuery;
import dev.asf.agentexecution.core.application.judgecanaries.JudgeCanariesCommand;
import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.AgentPin;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.CanaryFigures;
import dev.asf.agentexecution.core.domain.model.CanaryRules;
import dev.asf.agentexecution.core.domain.model.RoleWork;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunOutcome;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import dev.asf.agentexecution.core.domain.port.AgentPinRepository;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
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

/** Which runs and work items the figures of versions and the comparison of canaries rest on, and when runs end. */
@SpringBootTest(properties = {
    "asf.outbox.poll-interval=PT1H",
    "asf.canary.sweep-interval=PT1H",
    "asf.exhausted-runs.sweep-interval=PT1H",
    "asf.agents-dir=../config/agents",
    "asf.policies-dir=../config/policies",
    "asf.quality-file=../config/quality.yaml"
})
class AgentFiguresPersistenceTest {

    private static final AgentVersionNumber IN_USE = AgentVersionNumber.parse("1.2.0");
    private static final AgentVersionNumber CANARY = AgentVersionNumber.parse("1.1.0");
    private static final AgentVersionNumber OTHER = AgentVersionNumber.parse("1.0.0");

    /** The database keeps microseconds. */
    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MICROS);

    private static final Instant START = NOW.minus(Duration.ofDays(2));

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
    private AgentCanaries canaries;

    @Autowired
    private AgentPinRepository pins;

    @Autowired
    private RunRepository runs;

    @Autowired
    private CommandBus commands;

    @Autowired
    private QueryBus queries;

    @Autowired
    private JdbcClient jdbc;

    @BeforeEach
    void nothing() {
        jdbc.sql("truncate agent_execution.agent_canary cascade").update();
        jdbc.sql("truncate agent_execution.run cascade").update();
        jdbc.sql("delete from agent_execution.agent_release where sequence > 1").update();
        // As if it had been released long ago.
        jdbc.sql("update agent_execution.agent_release set released_at = ?")
                .param(Timestamp.from(NOW.minus(Duration.ofDays(400))))
                .update();
    }

    // ---- the cost of a version

    @Test
    void theCostOfAVersionIsThatOfItsCountedRunsSinceThen() {
        item(IN_USE).run("SUCCEEDED", 5).cost("1.00").run("FAILED", 5).cost("0.50");
        // Of a canary, which counts for the version just as well.
        var canary = canary("coder", IN_USE);
        new Item().pin("coder", IN_USE, canary.id()).run("SUCCEEDED", 5).cost("0.50");
        // None of these count.
        item(IN_USE).run("SUCCEEDED", 40).cost("8");
        item(OTHER).run("SUCCEEDED", 5).cost("8");
        item(IN_USE).run("CANCELLED", 5).cost("8").run("QUEUED", 5);
        item(IN_USE).run("FAILED", 5).cost("8").set("failure_cause = 'FACTORY'");
        item(IN_USE).run("FAILED", 5).cost("8").set("question = true");
        item(IN_USE).role("tester").run("SUCCEEDED", 5).cost("8");
        // A trial has no pin.
        new Item().run("SUCCEEDED", 5).cost("8").set("trial = true, purpose = 'TRIAL'");

        var cost = canaries.cost("coder", IN_USE, NOW.minus(Duration.ofDays(30)));

        assertThat(cost.workItems()).isEqualTo(2);
        assertThat(cost.costUsd()).isEqualByComparingTo("2.00");
        assertThat(cost.averageUsd()).isEqualByComparingTo("1.00");
        assertThat(cost.complete()).isTrue();
        assertThat(canaries.cost("coder", CANARY, NOW.minus(Duration.ofDays(30))).workItems()).isZero();
        assertThat(canaries.cost("coder", CANARY, NOW.minus(Duration.ofDays(30))).averageUsd()).isNull();
    }

    @Test
    void aCallWithoutAPriceMakesTheCostALowerBound() {
        item(IN_USE).run("SUCCEEDED", 5).cost("1.00");
        item(IN_USE).run("SUCCEEDED", 5).cost(null);
        // Without any call nothing is missing.
        item(IN_USE).run("SUCCEEDED", 5);

        var cost = canaries.cost("coder", IN_USE, NOW.minus(Duration.ofDays(30)));

        assertThat(cost.complete()).isFalse();
        assertThat(cost.workItems()).isEqualTo(3);
        assertThat(cost.costUsd()).isEqualByComparingTo("1.00");
    }

    // ---- the end of runs

    @Test
    void everyRunKeepsWhenItEnded() {
        var end = NOW.plusSeconds(30);
        assertThat(ended(run -> run.finish(1, new RunOutcome.Succeeded("s", "o"), end))).isEqualTo(end);
        assertThat(ended(run -> run.finish(1, new RunOutcome.DefectsFound("s", "f"), end))).isEqualTo(end);
        assertThat(ended(run -> run.finish(1, new RunOutcome.Failed("broken"), end))).isEqualTo(end);
        assertThat(ended(run -> run.cancel(end))).isEqualTo(end);
        assertThat(ended(run -> run.giveUp(NOW.plusSeconds(61), 1))).isEqualTo(NOW.plusSeconds(61));
        assertThat(ended(run -> run.renew(1, NOW.plusSeconds(90)))).isNull();
    }

    @Test
    void whatComesAfterTheEndDoesNotMoveIt() {
        var end = NOW.plusSeconds(30);
        var run = claimed();
        assertThat(runs.update(run.id(), one -> one.finish(1, new RunOutcome.Succeeded("s", "o"), end))).isTrue();

        assertThat(runs.update(
                        run.id(), one -> one.finish(1, new RunOutcome.Succeeded("s", "o"), end.plusSeconds(9))))
                .isFalse();
        // Stores the run again.
        assertThat(runs.update(run.id(), one -> one.transcriptRead("ann"))).isTrue();

        assertThat(runs.find(run.id()).orElseThrow().endedAt()).isEqualTo(end);
    }

    private Instant ended(Consumer<Run> change) {
        var run = claimed();
        runs.update(run.id(), one -> {
            change.accept(one);
            return true;
        });
        return runs.find(run.id()).orElseThrow().endedAt();
    }

    private Run claimed() {
        var run = Run.createNew(
                new RunId(UUID.randomUUID()),
                new RunTask(new WorkItemId(UUID.randomUUID()), "implement", "coder", "demo", "Do it"),
                IN_USE);
        runs.insertIfAbsent(run);
        runs.update(run.id(), one -> {
            one.claim(NOW, NOW.plusSeconds(60), 3, UUID.randomUUID().toString());
            return true;
        });
        return run;
    }

    // ---- canaries that are ready

    @Test
    void aCanaryIsNotedAsReadyOnce() {
        var canary = canary("coder", CANARY);
        for (int i = 0; i < 2; i++) {
            assertThat(readyAt(canary)).isNull();
            commands.push(new JudgeCanariesCommand());
            new Item().pin("coder", CANARY, canary.id()).run("SUCCEEDED", 0);
        }
        commands.push(new JudgeCanariesCommand());
        var ready = readyAt(canary);
        assertThat(ready).isNotNull();

        canaries.ready(canary.id(), NOW.plusSeconds(1_000));
        assertThat(readyAt(canary)).isEqualTo(ready);

        var stale = canaries.find(canary.id()).orElseThrow();
        stale.withdraw("ann", "why", CanaryFigures.NONE, NOW);
        assertThat(canaries.end(stale)).isTrue();
        assertThat(readyAt(canary)).isEqualTo(ready);
        assertThat(canaries.fellBackSince(NOW.minus(Duration.ofDays(1)))).isEmpty();
    }

    private Instant readyAt(AgentCanary canary) {
        return canaries.find(canary.id()).orElseThrow().readyAt();
    }

    @Test
    void findsTheCanariesThatFellBackSinceThen() {
        for (var end : List.of(NOW.minus(Duration.ofDays(8)), NOW.minus(Duration.ofDays(6)))) {
            var canary = canary("coder", CANARY);
            assertThat(canary.judge(new CanaryFigures(2, 2, 2, 2, BigDecimal.ONE), end)).isTrue();
            assertThat(canaries.end(canary)).isTrue();
        }

        assertThat(canaries.fellBackSince(NOW.minus(Duration.ofDays(7))))
                .singleElement()
                .satisfies(one -> assertThat(one.endedAt()).isEqualTo(NOW.minus(Duration.ofDays(6))));
    }

    // ---- the comparison

    @Test
    void theBaselineIsTheWorkOfTheReleasedVersionInTheSameRepositoriesBefore() {
        var canary = canary("coder", CANARY);
        new Item().pin("coder", CANARY, canary.id()).run("SUCCEEDED", 1).cost("3").took(100).ended("WorkItemDone");
        new Item().pin("coder", CANARY, canary.id()).run("SUCCEEDED", 1).cost("9");

        // From the last days before it to the first of the 90.
        item(IN_USE).run("SUCCEEDED", 3).cost("1").took(50).ended("WorkItemDone").rework(2);
        item(IN_USE).run("SUCCEEDED", 91).cost("2").took(150).ended("WorkItemDone");
        // None of these belongs to it.
        item(IN_USE).run("SUCCEEDED", 93).cost("8").run("SUCCEEDED", 5).cost("8").ended("WorkItemDone");
        item(IN_USE).run("SUCCEEDED", 1).cost("8").ended("WorkItemDone");
        item(OTHER).run("SUCCEEDED", 5).cost("8").ended("WorkItemDone");
        item(IN_USE).in("pr").run("SUCCEEDED", 5).cost("8").ended("WorkItemDone");
        // These do, and have not ended with a result.
        item(IN_USE).run("SUCCEEDED", 5).cost("8");
        item(IN_USE).run("SUCCEEDED", 5).cost("8").ended("WorkItemCancelled");
        // Released during the canary, which it does not replace.
        jdbc.sql("""
                        insert into agent_execution.agent_release (role, sequence, version, released_by, released_at, evaluated)
                        values ('coder', 2, '1.0.0', 'ann', ?, false)""")
                .param(Timestamp.from(START.plusSeconds(60)))
                .update();

        var comparison = comparison(canary);

        assertThat(comparison.canary().version()).isEqualTo("1.1.0");
        assertThat(comparison.canary().workItems()).isEqualTo(1);
        assertThat(comparison.canary().open()).isEqualTo(1);
        assertThat(comparison.canary().cost().averageUsd()).isEqualByComparingTo("3");
        assertThat(comparison.canary().runTime()).isEqualTo(new CanaryComparison.RunTime(100L, 1, 0));
        var baseline = comparison.baseline();
        assertThat(baseline.version()).isEqualTo("1.2.0");
        assertThat(baseline.workItems()).isEqualTo(2);
        assertThat(baseline.open()).isEqualTo(1);
        assertThat(baseline.cancelled()).isEqualTo(1);
        assertThat(baseline.cost().averageUsd()).isEqualByComparingTo("1.5");
        assertThat(baseline.reworkRounds()).isEqualByComparingTo("1");
        assertThat(baseline.runTime()).isEqualTo(new CanaryComparison.RunTime(100L, 2, 0));
        assertThat(comparison.tooFew()).isTrue();
    }

    @Test
    void aReleaseBeforeTheCanaryIsWhatItReplacesAndWithoutWorkTheBaselineIsMissing() {
        jdbc.sql("""
                        insert into agent_execution.agent_release (role, sequence, version, released_by, released_at, evaluated)
                        values ('coder', 2, '1.0.0', 'ann', ?, false)""")
                .param(Timestamp.from(START.minusSeconds(60)))
                .update();
        item(IN_USE).run("SUCCEEDED", 5).ended("WorkItemDone");

        var baseline = comparison(canary("coder", CANARY)).baseline();

        assertThat(baseline.version()).isEqualTo("1.0.0");
        assertThat(baseline.missing()).isEqualTo("NO_WORK");
    }

    @Test
    void aRunThatEndedBeforeTimesWereKeptIsCounted() {
        var canary = canary("coder", CANARY);
        var id = new Item().pin("coder", CANARY, canary.id()).run("SUCCEEDED", 1).took(60).run("SUCCEEDED", 1).id;

        assertThat(canaries.work(canary.id()))
                .containsExactly(new RoleWork(
                        id, 2, BigDecimal.ZERO, true, Duration.ofSeconds(60), 1));
        assertThat(queries.push(new FindCanaryComparisonQuery("tester", canary.id())).isSuccess()).isFalse();
        assertThat(queries.push(new FindCanaryComparisonQuery("coder", UUID.randomUUID())).isSuccess()).isFalse();
    }

    // ---- helpers

    private CanaryComparison comparison(AgentCanary canary) {
        DomainQueryResponse<CanaryComparison> response =
                queries.push(new FindCanaryComparisonQuery("coder", canary.id()));
        return response.getResponse();
    }

    private AgentCanary canary(String role, AgentVersionNumber version) {
        var canary = AgentCanary.start(
                role, version, List.of("demo"), new CanaryRules(2, 40, 30), BigDecimal.TEN, "ann", "why", false, START);
        assertThat(canaries.add(canary)).isTrue();
        return canary;
    }

    /** A work item that got this version of the Coder by its release. */
    private Item item(AgentVersionNumber version) {
        return new Item().pin("coder", version, null);
    }

    private class Item {

        private final WorkItemId id = new WorkItemId(UUID.randomUUID());
        private String repository = "demo";
        private String role = "coder";
        private UUID lastRun;

        private Item pin(String role, AgentVersionNumber version, UUID canary) {
            pins.pin(new AgentPin(id, role, version, canary), _ -> {});
            return this;
        }

        /** For its later runs. */
        private Item role(String role) {
            this.role = role;
            return this;
        }

        private Item in(String repository) {
            this.repository = repository;
            return this;
        }

        private Item run(String status, int daysAgo) {
            lastRun = UUID.randomUUID();
            jdbc.sql("""
                            insert into agent_execution.run (id, work_item_id, stage, agent_role, instructions, status,
                                repository, agent_version, failure_cause, requested_at)
                            values (?, ?, 'implement', ?, 'Do it', ?, ?, '1.1.0', ?, ?)""")
                    .params(
                            lastRun, id.value(), role, status, repository, status.equals("FAILED") ? "AGENT" : null,
                            Timestamp.from(NOW.minus(Duration.ofDays(daysAgo))))
                    .update();
            return this;
        }

        private Item set(String assignment) {
            jdbc.sql("update agent_execution.run set " + assignment + " where id = ?").param(lastRun).update();
            return this;
        }

        private Item took(int seconds) {
            return set("claimed_at = requested_at, ended_at = requested_at + interval '%d seconds'".formatted(seconds));
        }

        /** A call of the last run; without a price if {@code cost} is null. */
        private Item cost(String cost) {
            var call = UUID.randomUUID();
            jdbc.sql("insert into agent_execution.model_call (id, run_id, answered_at) values (?, ?, now())")
                    .params(call, lastRun)
                    .update();
            jdbc.sql("""
                            insert into agent_execution.model_usage (call_id, position, model, input_tokens,
                                cache_write_5m_tokens, cache_write_1h_tokens, cache_read_tokens, output_tokens, cost_usd)
                            values (?, 0, 'm', 1, 0, 0, 0, 1, cast(? as numeric))""")
                    .params(call, cost)
                    .update();
            return this;
        }

        private Item ended(String type) {
            entry(type);
            return this;
        }

        private Item rework(int rounds) {
            for (int i = 0; i < rounds; i++) {
                entry("ReworkRoundStarted");
            }
            return this;
        }

        private void entry(String type) {
            jdbc.sql("""
                            insert into governance.audit_entry (event_id, recorded_at, type, work_item_id, detail)
                            values (?, now(), ?, ?, '{}')""")
                    .params(UUID.randomUUID(), type, id.value())
                    .update();
        }
    }
}
