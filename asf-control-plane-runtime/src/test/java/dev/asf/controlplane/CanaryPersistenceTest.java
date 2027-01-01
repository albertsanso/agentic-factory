package dev.asf.controlplane;

import dev.asf.agentexecution.core.domain.model.ReviewCounts;
import dev.asf.agentexecution.core.domain.model.ReviewedChange;
import dev.asf.agentexecution.core.domain.port.ReviewedChanges;
import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.agentexecution.core.CanaryRecord;
import dev.asf.agentexecution.core.CanaryRejection;
import dev.asf.agentexecution.core.application.findagentcanaries.FindAgentCanariesQuery;
import dev.asf.agentexecution.core.application.judgecanaries.JudgeCanariesCommand;
import dev.asf.agentexecution.core.application.releaseagentversion.ReleaseAgentVersionCommand;
import dev.asf.agentexecution.core.application.withdrawcanary.WithdrawCanaryCommand;
import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.AgentPin;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.CanaryFigures;
import dev.asf.agentexecution.core.domain.model.CanaryLimit;
import dev.asf.agentexecution.core.domain.model.CanaryRules;
import dev.asf.agentexecution.core.domain.model.CanaryStatus;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import dev.asf.agentexecution.core.domain.port.AgentPinRepository;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Subscription;
import dev.asf.workmanagement.api.WorkItemBlocked;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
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

/** What the database promises about canaries of agent versions, and what their figures count. */
@SpringBootTest(properties = {
    "asf.outbox.poll-interval=PT1H",
    "asf.canary.sweep-interval=PT1H",
    "asf.agents-dir=../config/agents",
    "asf.policies-dir=../config/policies",
    "asf.quality-file=../config/quality.yaml"
})
class CanaryPersistenceTest {

    private static final AgentVersionNumber IN_USE = AgentVersionNumber.parse("1.2.0");
    private static final AgentVersionNumber CANARY = AgentVersionNumber.parse("1.1.0");
    private static final AgentVersionNumber OTHER = AgentVersionNumber.parse("1.0.0");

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
    private ReviewedChanges reviews;

    @Autowired
    private AgentPinRepository pins;

    @Autowired
    private ReleasedVersions releases;

    @Autowired
    private CommandBus commands;

    @Autowired
    private QueryBus queries;

    @Autowired
    private Subscription<WorkItemBlocked> recordUsedUpRounds;

    @Autowired
    private JdbcClient jdbc;

    @BeforeEach
    void onlyTheFirstReleaseOfTheCoder() {
        jdbc.sql("truncate agent_execution.agent_canary cascade").update();
        jdbc.sql("truncate agent_execution.reviewed_change").update();
        jdbc.sql("delete from agent_execution.agent_release where sequence > 1").update();
        jdbc.sql("truncate platform.outbox").update();
        assertThat(releases.latest("coder").orElseThrow().version()).isEqualTo(IN_USE);
    }

    // ---- starting and ending

    @Test
    void keepsACanaryWithItsLimitsAndHowItEnded() {
        var started = start("demo", "api");

        var running = canaries.running("coder").orElseThrow();
        assertThat(running).usingRecursiveComparison().ignoringFields("events", "domainEvents").isEqualTo(started);
        assertThat(events()).containsExactly("AgentCanaryStarted");

        assertThat(running.judge(new CanaryFigures(2, 2, 3, 1, new BigDecimal("1.5")), Instant.EPOCH)).isTrue();
        assertThat(canaries.end(running)).isTrue();

        assertThat(canaries.running("coder")).isEmpty();
        var ended = canaries.find(started.id()).orElseThrow();
        assertThat(ended.status()).isEqualTo(CanaryStatus.FELL_BACK);
        assertThat(ended.exceeded()).isEqualTo(CanaryLimit.BLOCKED_WORK_ITEMS);
        assertThat(ended.figures()).isEqualTo(new CanaryFigures(2, 2, 3, 1, new BigDecimal("1.5")));
        assertThat(ended.endedBy()).isNull();
        assertThat(events()).containsExactly("AgentCanaryStarted", "AgentCanaryEnded");
    }

    @Test
    void ofTwoThatStartAtOnceOneIsRefusedAndAnotherRoleIsNotInTheWay() throws Exception {
        var both = new CyclicBarrier(2);
        Callable<Boolean> start = () -> {
            var canary = canary("coder", CANARY, "demo");
            both.await();
            return canaries.add(canary);
        };
        try (var threads = Executors.newFixedThreadPool(2)) {
            var first = threads.submit(start);
            var second = threads.submit(start);
            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(true, false);
        }

        assertThat(canaries.history("coder")).hasSize(1);
        assertThat(events()).containsExactly("AgentCanaryStarted");
        assertThat(canaries.add(canary("tester", CANARY, "demo"))).isTrue();
    }

    @Test
    void anEndedCanaryLeavesRoomForAnotherWhichCountsAnew() {
        var first = start("demo");
        workItem(first).run("FAILED", "AGENT");
        withdraw(first);

        var second = start("demo");

        assertThat(canaries.history("coder")).extracting(AgentCanary::id).containsExactly(second.id(), first.id());
        assertThat(canaries.figures(second.id()).workItems()).isZero();
        assertThat(canaries.figures(first.id()).workItems()).isEqualTo(1);
    }

    @Test
    void theReleaseOfItsVersionEndsTheCanary() {
        var canary = start("demo");

        var response = commands.push(new ReleaseAgentVersionCommand("coder", "1.1.0", "bob", "It went well"));

        assertThat(response.isSuccess()).isTrue();
        assertThat(releases.latest("coder").orElseThrow().version()).isEqualTo(CANARY);
        var ended = canaries.find(canary.id()).orElseThrow();
        assertThat(ended.status()).isEqualTo(CanaryStatus.RELEASED);
        assertThat(ended.endedBy()).isEqualTo("bob");
        assertThat(events())
                .containsExactlyInAnyOrder("AgentCanaryStarted", "AgentCanaryEnded", "AgentVersionReleased");
    }

    @Test
    void aReleaseWhoseCanaryFellBackMeanwhileIsRefusedAndStoresNothing() {
        start("demo");
        var asked = canaries.running("coder").orElseThrow();
        var judged = canaries.running("coder").orElseThrow();
        judged.judge(new CanaryFigures(2, 2, 2, 2, BigDecimal.ZERO), Instant.EPOCH);
        assertThat(canaries.end(judged)).isTrue();

        asked.released("bob", CanaryFigures.NONE, Instant.EPOCH);
        var release = releases.latest("coder").orElseThrow()
                .followedBy(CANARY, "bob", "It went well", false, Instant.EPOCH);

        assertThat(releases.add(release, asked)).isFalse();
        assertThat(releases.history("coder")).hasSize(1);
        assertThat(canaries.find(asked.id()).orElseThrow().status()).isEqualTo(CanaryStatus.FELL_BACK);
        assertThat(events()).containsExactly("AgentCanaryStarted", "AgentCanaryEnded");
    }

    @Test
    void aReleaseThatAnotherCameBeforeLeavesTheCanaryRunning() {
        start("demo");
        var asked = canaries.running("coder").orElseThrow();
        asked.released("bob", CanaryFigures.NONE, Instant.EPOCH);
        var late = releases.latest("coder").orElseThrow().followedBy(CANARY, "bob", "why", false, Instant.EPOCH);
        assertThat(commands.push(new ReleaseAgentVersionCommand("coder", "1.0.0", "ann", "Go back")).isSuccess())
                .isTrue();

        assertThat(releases.add(late, asked)).isFalse();

        // The release of the other version left the canary running too.
        assertThat(canaries.running("coder")).isPresent();
        assertThat(releases.latest("coder").orElseThrow().version()).isEqualTo(OTHER);
        assertThat(events()).containsExactly("AgentCanaryStarted", "AgentVersionReleased");
    }

    @Test
    void aWithdrawalNeedsAReasonAndHappensOnce() {
        var canary = start("demo");

        assertThat(commands.push(new WithdrawCanaryCommand("coder", canary.id(), "bob", " ")).getResponse())
                .isInstanceOf(CanaryRejection.Invalid.class);
        assertThat(canaries.running("coder")).isPresent();

        withdraw(canary);
        assertThat(canaries.find(canary.id()).orElseThrow().endReason()).isEqualTo("Enough");
        assertThat(commands.push(new WithdrawCanaryCommand("coder", canary.id(), "bob", "again")).getResponse())
                .isInstanceOf(CanaryRejection.Refused.class);
    }

    // ---- used-up rounds

    @Test
    void usedUpRoundsMarkThePinsOfTheNamedRolesOnce() {
        var canary = start("demo");
        var item = workItem(canary);
        item.pin("tester", null);
        item.pin("reviewer", null);
        var blocked = new WorkItemBlocked(item.id, "demo", "stage", List.of("coder", "tester", "planner"));

        recordUsedUpRounds.handler().accept(UUID.randomUUID(), blocked);
        var first = marked(item);
        recordUsedUpRounds.handler().accept(UUID.randomUUID(), blocked);

        assertThat(first).extracting(Mark::role).containsExactly("coder", "tester");
        assertThat(marked(item)).isEqualTo(first);
    }

    @Test
    void aBlockWithoutRolesOrPinsMarksNothing() {
        var item = workItem(start("demo"));

        recordUsedUpRounds.handler().accept(UUID.randomUUID(), new WorkItemBlocked(item.id, "demo", "stage", null));
        recordUsedUpRounds.handler().accept(
                UUID.randomUUID(),
                new WorkItemBlocked(new WorkItemId(UUID.randomUUID()), "demo", "stage", List.of("coder")));

        assertThat(jdbc.sql("select count(*) from agent_execution.agent_pin where rounds_used_at is not null")
                        .query(Long.class)
                        .single())
                .isZero();
    }

    // ---- figures

    @Test
    void failuresOfTheFactoryAndCancelledRunsDoNotExist() {
        var canary = start("demo");
        workItem(canary).run("SUCCEEDED", null, "1.00").run("FAILED", "FACTORY", "8.00").run("CANCELLED", null, "8.00");
        // Failed before causes were recorded, which counts as the factory's.
        workItem(canary).run("FAILED", null, "8.00");
        workItem(canary).run("FAILED", "FACTORY", "8.00").run("CANCELLED", null).run("RUNNING", null).run("QUEUED", null);
        workItem(canary);

        assertFigures(canary, 1, 0, 1, 0, "1.00");
    }

    @Test
    void aQuestionToPeopleDoesNotExistEither() {
        var canary = start("demo");
        workItem(canary).run("FAILED", "AGENT", "8.00").asked();
        workItem(canary).run("FAILED", "AGENT", "8.00").asked().run("SUCCEEDED", null, "1.00");

        assertFigures(canary, 1, 0, 1, 0, "1.00");
    }

    @Test
    void aWorkItemCountsOnceHoweverManyRunsAndTasksItHas() {
        var canary = start("demo");
        workItem(canary)
                .run("SUCCEEDED", null, "1.00")
                .run("DEFECTS_FOUND", null, "0.50")
                .run("FAILED", "AGENT", "0.25")
                .run("FAILED", "AGENT", "0.25");
        workItem(canary).run("SUCCEEDED", null, "2.00");

        assertFigures(canary, 2, 1, 5, 2, "4.00");
    }

    @Test
    void aCallWithoutAPriceAddsNothingAndSeveralAreAddedUp() {
        var canary = start("demo");
        var item = workItem(canary).run("SUCCEEDED", null, "1.00");
        item.call("0.50");
        item.call(null);

        assertFigures(canary, 1, 0, 1, 0, "1.50");
    }

    @Test
    void aDefectFoundAfterTheMergeCountsTheWorkOfTheWritingRoleAsBlockedOnce() {
        var canary = start("demo");
        var defective = workItem(canary).run("SUCCEEDED", null);
        var blocked = workItem(canary).run("FAILED", "AGENT");
        var clean = workItem(canary).run("SUCCEEDED", null);
        var others = workItem(canary).run("SUCCEEDED", null);
        review(defective, "coder", true);
        review(blocked, "coder", true);
        review(clean, "coder", false);
        review(others, "tester", true);

        assertFigures(canary, 4, 2, 4, 1, "0");
        assertThat(reviews.of("coder"))
                .containsExactly(java.util.Map.entry(CANARY, new ReviewCounts(3, 2)));
    }

    @Test
    void aCanaryFallsBackBecauseOfDefectsInWhatItWrote() {
        start("demo");
        var canary = canaries.running("coder").orElseThrow();
        var one = workItem(canary).run("SUCCEEDED", null);
        var other = workItem(canary).run("SUCCEEDED", null);
        commands.push(new JudgeCanariesCommand());
        assertThat(canaries.running("coder")).isPresent();

        review(one, "coder", true);
        review(other, "coder", false);
        commands.push(new JudgeCanariesCommand());

        assertThat(record().status()).isEqualTo("FELL_BACK");
        assertThat(record().exceeded()).isEqualTo("BLOCKED_WORK_ITEMS");
    }

    private void review(Item item, String role, boolean defect) {
        reviews.add(new ReviewedChange(item.id, role, CANARY, defect, Instant.EPOCH));
    }

    @Test
    void workThatAPersonRetriedStaysBlocked() {
        var canary = start("demo");
        workItem(canary).run("FAILED", "AGENT").run("SUCCEEDED", null);
        var rounds = workItem(canary).run("SUCCEEDED", null);
        pins.markRoundsUsed(rounds.id, List.of("coder"), Instant.EPOCH);
        rounds.run("SUCCEEDED", null);
        // Marked for another role, so that nothing is said about the canary.
        var others = workItem(canary).run("SUCCEEDED", null);
        others.pin("tester", null);
        pins.markRoundsUsed(others.id, List.of("tester"), Instant.EPOCH);
        // Without a run that counts, it does not count as blocked either.
        var none = workItem(canary).run("FAILED", "FACTORY");
        pins.markRoundsUsed(none.id, List.of("coder"), Instant.EPOCH);

        assertFigures(canary, 3, 2, 5, 1, "0");
    }

    @Test
    void otherRolesAndWorkThatGotTheVersionOtherwiseDoNotCount() {
        var canary = start("demo");
        var item = workItem(canary).run("SUCCEEDED", null, "1.00");
        item.pin("tester", null);
        item.run("tester", "FAILED", "AGENT", "5.00");
        var before = new Item();
        before.pin("coder", null);
        before.run("FAILED", "AGENT", "5.00");

        assertFigures(canary, 1, 0, 1, 0, "1.00");
    }

    @Test
    void theRecordShowsTheFiguresSoFarAndKeepsThoseAtTheEnd() {
        var canary = start("demo");
        var item = workItem(canary).run("SUCCEEDED", null, "1.00");
        assertThat(record().figures().workItems()).isEqualTo(1);
        assertThat(record().figures().averageCostUsd()).isEqualByComparingTo("1");
        assertThat(record().limits()).isEqualTo(new CanaryRecord.Limits(2, 40, 30, new BigDecimal("2")));

        withdraw(canary);
        item.run("FAILED", "AGENT", "1.00");

        assertThat(record().status()).isEqualTo("WITHDRAWN");
        assertThat(record().figures().runs()).isEqualTo(1);
        assertThat(record().figures().failedRuns()).isZero();
    }

    // ---- judging

    @Test
    void aSweepEndsWhatExceedsALimitAndNothingElse() {
        var canary = start("demo");
        workItem(canary).run("FAILED", "AGENT");
        commands.push(new JudgeCanariesCommand());
        assertThat(canaries.running("coder")).isPresent();

        workItem(canary).run("SUCCEEDED", null);
        commands.push(new JudgeCanariesCommand());
        commands.push(new JudgeCanariesCommand());

        var record = record();
        assertThat(record.status()).isEqualTo("FELL_BACK");
        assertThat(record.exceeded()).isEqualTo("BLOCKED_WORK_ITEMS");
        assertThat(record.figures()).isEqualTo(new CanaryRecord.Figures(2, 1, 2, 1, new BigDecimal("0.000000")));
        assertThat(record.endedBy()).isNull();
        assertThat(events()).containsExactly("AgentCanaryStarted", "AgentCanaryEnded");
    }

    @Test
    void aSweepAfterAWithdrawalChangesNothing() {
        var canary = start("demo");
        workItem(canary).run("FAILED", "AGENT");
        workItem(canary).run("FAILED", "AGENT");
        // Read by the sweep before the withdrawal, and stored after it.
        var stale = canaries.running("coder").orElseThrow();
        withdraw(canary);
        var withdrawn = record();

        assertThat(stale.judge(canaries.figures(canary.id()), Instant.EPOCH)).isTrue();
        assertThat(canaries.end(stale)).isFalse();
        commands.push(new JudgeCanariesCommand());

        assertThat(record()).isEqualTo(withdrawn);
        assertThat(withdrawn.status()).isEqualTo("WITHDRAWN");
        assertThat(events()).containsExactly("AgentCanaryStarted", "AgentCanaryEnded");
    }

    // ---- helpers

    private AgentCanary start(String... repositories) {
        var canary = canary("coder", CANARY, repositories);
        assertThat(canaries.add(canary)).isTrue();
        return canary;
    }

    private static AgentCanary canary(String role, AgentVersionNumber version, String... repositories) {
        return AgentCanary.start(
                role, version, List.of(repositories), new CanaryRules(2, 40, 30), new BigDecimal("2"), "ann", "why",
                false, Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
    }

    private void withdraw(AgentCanary canary) {
        assertThat(commands.push(new WithdrawCanaryCommand("coder", canary.id(), "bob", "Enough")).isSuccess())
                .isTrue();
    }

    private CanaryRecord record() {
        DomainQueryResponse<List<CanaryRecord>> response = queries.push(new FindAgentCanariesQuery("coder"));
        return response.getResponse().getFirst();
    }

    private List<String> events() {
        return jdbc.sql("select type from platform.outbox where type like 'Agent%' order by id")
                .query(String.class)
                .list();
    }

    private void assertFigures(AgentCanary canary, int workItems, int blocked, int runs, int failed, String cost) {
        var figures = canaries.figures(canary.id());
        assertThat(figures.workItems()).as("work items").isEqualTo(workItems);
        assertThat(figures.blockedWorkItems()).as("blocked").isEqualTo(blocked);
        assertThat(figures.runs()).as("runs").isEqualTo(runs);
        assertThat(figures.failedRuns()).as("failed runs").isEqualTo(failed);
        assertThat(figures.costUsd()).as("cost").isEqualByComparingTo(cost);
    }

    private record Mark(String role, Instant at) {}

    private List<Mark> marked(Item item) {
        return jdbc.sql("""
                        select role, rounds_used_at from agent_execution.agent_pin
                        where work_item_id = ? and rounds_used_at is not null order by role""")
                .param(item.id.value())
                .query((row, _) -> new Mark(row.getString(1), row.getTimestamp(2).toInstant()))
                .list();
    }

    /** A work item that got its Coder from the canary. */
    private Item workItem(AgentCanary canary) {
        var item = new Item();
        item.pin("coder", canary.id());
        return item;
    }

    private class Item {

        private final WorkItemId id = new WorkItemId(UUID.randomUUID());
        private UUID lastRun;

        private void pin(String role, UUID canary) {
            var pin = new AgentPin(id, role, CANARY, canary);
            pins.pin(pin, held -> assertThat(held).isEqualTo(pin));
        }

        private Item run(String status, String cause) {
            return run("coder", status, cause, null);
        }

        private Item run(String status, String cause, String cost) {
            return run("coder", status, cause, cost);
        }

        private Item run(String role, String status, String cause, String cost) {
            lastRun = UUID.randomUUID();
            jdbc.sql("""
                            insert into agent_execution.run (id, work_item_id, stage, agent_role, instructions, status,
                                repository, agent_version, failure_cause)
                            values (?, ?, 'implement', ?, 'Do it', ?, 'demo', '1.1.0', ?)""")
                    .params(lastRun, id.value(), role, status, cause)
                    .update();
            if (cost != null) {
                call(cost);
            }
            return this;
        }

        /** The last run ended with a question. */
        private Item asked() {
            jdbc.sql("update agent_execution.run set question = true where id = ?").param(lastRun).update();
            return this;
        }

        /** A call of the last run; without a price if {@code cost} is null. */
        private void call(String cost) {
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
        }
    }
}
