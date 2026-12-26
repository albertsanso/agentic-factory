package dev.asf.controlplane;

import dev.asf.agentexecution.core.RunFilter;
import dev.asf.agentexecution.core.domain.model.ReplayRef;
import dev.asf.agentexecution.core.domain.model.RunStart;
import dev.asf.agentexecution.core.domain.port.Replays;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.agentexecution.core.RunPage;
import dev.asf.agentexecution.core.RunSummary;
import dev.asf.agentexecution.core.RunTrace;
import dev.asf.agentexecution.core.application.findruns.FindRunsQuery;
import dev.asf.agentexecution.core.application.findruntrace.FindRunTraceQuery;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.FailureCause;
import dev.asf.agentexecution.core.domain.model.ModelCall;
import dev.asf.agentexecution.core.domain.model.ModelCallContent;
import dev.asf.agentexecution.core.domain.model.ModelUsage;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunOutcome;
import dev.asf.agentexecution.core.domain.model.RunPurpose;
import dev.asf.agentexecution.core.domain.model.RunStatus;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.agentexecution.core.domain.port.ModelCallRepository;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.knowledge.api.NewArtifact;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import tools.jackson.databind.json.JsonMapper;

/** What is kept of each attempt, and what the database answers about runs and their traces. */
@SpringBootTest(properties = {
    "asf.outbox.poll-interval=PT1H",
    "asf.exhausted-runs.sweep-interval=PT1H",
    "asf.agents-dir=../config/agents",
    "asf.policies-dir=../config/policies",
    "asf.quality-file=../config/quality.yaml"
})
class RunTracePersistenceTest {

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
    private RunRepository runs;

    @Autowired
    private ModelCallRepository modelCalls;

    @Autowired
    private Replays replays;

    @Autowired
    private ArtifactStore artifacts;

    @Autowired
    private QueryBus queries;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private JsonMapper json;

    /** The claim takes the oldest run, so nothing of another test may wait. */
    @BeforeEach
    void noRuns() {
        jdbc.sql("""
                truncate agent_execution.run, agent_execution.run_attempt, agent_execution.model_call,
                    agent_execution.model_usage, agent_execution.model_call_content, agent_execution.tool_call,
                    agent_execution.tool_call_result, platform.outbox cascade""").update();
    }

    // ---- attempts

    private static final Instant T0 = Instant.parse("2026-01-01T10:00:00Z");
    private static final Duration LEASE = Duration.ofMinutes(1);

    @Test
    void keepsTheTimesOfEveryAttemptThroughALostLease() {
        var id = queued("coder", "demo");
        claim(T0);
        claim(T0.plus(Duration.ofMinutes(10)));
        assertThat(runs.update(id, run -> run.finish(2, new RunOutcome.Succeeded("done", "out"), T0.plusSeconds(700))))
                .isTrue();
        // A repeated report is refused and changes nothing.
        assertThat(runs.update(id, run -> run.finish(2, new RunOutcome.Succeeded("done", "out"), T0.plusSeconds(900))))
                .isFalse();

        // The first attempt ended when its lease did, not when another worker took over.
        assertThat(attempts(id)).containsExactly("1 0 60", "2 600 700");
    }

    @Test
    void endsTheAttemptOfAFailureAndOfACancellationWhileRunning() {
        var failed = queued("coder", "demo");
        claim(T0);
        runs.update(failed, run -> run.finish(1, new RunOutcome.Failed("broke", FailureCause.AGENT), T0.plusSeconds(5)));
        var cancelled = queued("coder", "demo");
        claim(T0);
        runs.update(cancelled, run -> run.cancel(T0.plusSeconds(7)));

        assertThat(attempts(failed)).containsExactly("1 0 5");
        assertThat(attempts(cancelled)).containsExactly("1 0 7");
    }

    @Test
    void keepsNoAttemptOfARunThatIsCancelledWhileItWaits() {
        var id = queued("coder", "demo");

        assertThat(runs.update(id, run -> run.cancel(T0))).isTrue();

        assertThat(attempts(id)).isEmpty();
    }

    @Test
    void keepsTheAttemptOfAModelCallAlsoWhenItsContentWasOmitted() {
        var id = queued("coder", "demo");
        var run = claim(T0);
        var omitted = UUID.randomUUID();
        modelCalls.insertIfAbsent(ModelCall.createNew(
                omitted, id, run.task(), T0, List.of(usage("0.1")), List.of(),
                new ModelCallContent(run.task().workItemId(), 1, 0, "too large", null)));
        var summary = UUID.randomUUID();
        modelCalls.insertIfAbsent(ModelCall.createNew(
                summary, id, run.task(), T0, List.of(usage("0.1")), List.of(),
                new ModelCallContent(run.task().workItemId(), 1, 0, null,
                        "{\"answer\":{\"replacesTurnsBefore\":2,\"toolCalls\":[]}}")));

        assertThat(jdbc.sql("select attempt || ' ' || shortened from agent_execution.model_call "
                                + "where run_id = ? order by shortened")
                        .param(id.value())
                        .query(String.class)
                        .list())
                .containsExactly("1 false", "1 true");
    }

    @Test
    void findsTheArtifactsOfOneRunWithoutTheirContent() {
        var work = new WorkItemId(UUID.randomUUID());
        var id = new RunId(UUID.randomUUID());
        assertThat(artifacts.ofRun(id)).isEmpty();
        artifacts.store(report(work, id, 1));
        artifacts.store(change(work, id, 1));
        // What a merge writes names the run of the task, and no attempt of it.
        artifacts.store(change(work, id, 0));
        artifacts.store(report(work, new RunId(UUID.randomUUID()), 1));

        assertThat(artifacts.ofRun(id))
                .extracting(record -> record.type() + " " + record.attempt())
                .containsExactly("report 1", "change-set 1", "change-set 0");

        var run = Run.createExisting(
                id, new RunTask(work, "implement", "coder", "demo", "x"), AgentVersionNumber.parse("1.0.0"),
                RunStatus.SUCCEEDED, 1, null, null, false, new RunOutcome.Succeeded("", ""));
        var trace = RunTrace.of(
                run,
                new dev.asf.agentexecution.core.domain.model.RunRecords(
                        T0, List.of(), List.of(), List.of(), List.of(), List.of()),
                artifacts.ofRun(id),
                false,
                T0);
        assertThat(trace.attempts().getFirst().steps()).hasSize(2);
    }

    // ---- the list

    @Test
    void listsRunsNewestFirstWithEachFilterAndPurpose() {
        var coder = queued("coder", "demo");
        var tester = queued("tester", "api");
        var trial = save(Run.createTrial(newId(), task("coder", "demo"), version()));
        var proposal = save(Run.createProposal(newId(), task("iteration-planner", ""), version()));
        // As an earlier release wrote it: the purpose follows from the trial.
        jdbc.sql("update agent_execution.run set purpose = null where id in (?, ?)")
                .params(coder.value(), trial.value())
                .update();
        claim(T0);
        runs.update(coder, run -> run.finish(1, new RunOutcome.Failed("broke", FailureCause.AGENT), T0.plusSeconds(3)));
        modelCalls.insertIfAbsent(ModelCall.createNew(
                UUID.randomUUID(), coder, task("coder", "demo"), T0, List.of(usage("0.25"), usage(null)), List.of(),
                null));

        assertThat(ids(list(new RunFilter(null, null, null, null))))
                .containsExactly(proposal, trial, tester, coder);
        assertThat(ids(list(new RunFilter("coder", null, null, null)))).containsExactly(trial, coder);
        assertThat(ids(list(new RunFilter("coder", RunStatus.FAILED, null, null)))).containsExactly(coder);
        assertThat(ids(list(new RunFilter(null, null, "api", null)))).containsExactly(tester);
        assertThat(ids(list(new RunFilter(null, null, null, RunPurpose.WORK)))).containsExactly(tester, coder);
        assertThat(ids(list(new RunFilter(null, null, null, RunPurpose.TRIAL)))).containsExactly(trial);
        assertThat(ids(list(new RunFilter(null, null, null, RunPurpose.PROPOSAL))))
                .containsExactly(proposal);

        var failed = list(new RunFilter(null, RunStatus.FAILED, null, null)).runs().getFirst();
        assertThat(failed.costUsd()).isEqualByComparingTo("0.25");
        assertThat(failed.costComplete()).isFalse();
        assertThat(failed.durationMillis()).isEqualTo(3000);
        assertThat(failed.startedAt()).isEqualTo(T0);
        assertThat(failed.workItemId()).isNotNull();
        assertThat(failed.subjectId()).isNull();
    }

    @Test
    void pagesWithoutRepeatingOrLeavingOutARunAlsoAtEqualTimesAndWhileRunsStart() {
        var first = new ArrayList<RunId>();
        for (int i = 0; i < 70; i++) {
            first.add(queued("coder", "demo"));
        }
        // Sixty of them were requested at the same instant, across the border of the pages.
        jdbc.sql("update agent_execution.run set requested_at = ? where id in "
                        + "(select id from agent_execution.run order by requested_at limit 60)")
                .param(Timestamp.from(T0))
                .update();

        var page = list(new RunFilter(null, null, null, null), null);
        queued("coder", "demo");
        var next = list(new RunFilter(null, null, null, null), page.next());

        assertThat(page.runs()).hasSize(50);
        assertThat(next.runs()).hasSize(20);
        assertThat(next.next()).isNull();
        var seen = new ArrayList<>(ids(page));
        seen.addAll(ids(next));
        assertThat(seen).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(first);
        DomainQueryResponse<RunPage> wrong =
                queries.push(new FindRunsQuery(new RunFilter(null, null, null, null), "no-cursor"));
        assertThat(wrong.isSuccess()).isFalse();
    }

    @Test
    void answersTheTraceOfAThousandStepsInTime() {
        var id = queued("coder", "demo");
        claim(T0);
        jdbc.sql("""
                insert into agent_execution.tool_call (id, run_id, attempt, call_id, tool, admitted_at, decision,
                        arguments_size, arguments_sha256, outcome, duration_ms)
                select gen_random_uuid(), ?, 1, 'c' || n, 'read_file', ?::timestamptz + n * interval '1 second',
                       'ALLOWED', 10, 'ab', 'OK', 5
                from generate_series(1, 500) n""")
                .params(id.value(), Timestamp.from(T0))
                .update();
        for (int i = 0; i < 500; i++) {
            modelCalls.insertIfAbsent(ModelCall.createNew(
                    UUID.randomUUID(), id, task("coder", "demo"), T0.plusSeconds(i), List.of(usage("0.01")),
                    List.of(), null));
        }
        // The first answer also warms up the statements and the mapping to JSON.
        trace(id);

        var before = System.nanoTime();
        var body = json.writeValueAsString(trace(id));
        var took = Duration.ofNanos(System.nanoTime() - before);

        assertThat(trace(id).totals().modelCalls() + trace(id).totals().toolCalls()).isEqualTo(1000);
        assertThat(body).contains("read_file");
        assertThat(took).isLessThan(Duration.ofMillis(500));
    }

    // ---- replays

    @Test
    void refusesOneOfTwoReplaysThatAreRequestedAtOnceAndNamesTheOther() throws Exception {
        var repeated = queued("coder", "demo");
        var start = new RunStart("0123456789012345678901234567890123456789", null, null, null);
        var barrier = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Optional<RunId>> request = () -> {
                var replay = replayOf(repeated, start);
                barrier.await();
                return replays.insert(replay);
            };
            var first = executor.submit(request);
            var second = executor.submit(request);
            var answers = List.of(first.get(), second.get());

            var stored = replays.of(repeated);
            assertThat(stored).hasSize(1);
            assertThat(answers).containsExactlyInAnyOrder(Optional.empty(), Optional.of(stored.getFirst().runId()));
        }
        assertThat(outbox("ReplayRequested")).isEqualTo(1);
        // Once it has ended, another may be asked for, and the earlier one stays.
        var one = replays.of(repeated).getFirst();
        assertThat(runs.update(one.runId(), run -> run.stop("ops", T0))).isTrue();
        assertThat(replays.insert(replayOf(repeated, start))).isEmpty();
        assertThat(replays.of(repeated)).extracting(ReplayRef::status)
                .containsExactly(RunStatus.CANCELLED, RunStatus.QUEUED);
        assertThat(outbox("ReplayStopped")).isEqualTo(1);
        var loaded = runs.find(one.runId()).orElseThrow();
        assertThat(loaded.purpose()).isEqualTo(RunPurpose.REPLAY);
        assertThat(loaded.replayOf()).isEqualTo(repeated);
        assertThat(loaded.requestedBy()).isEqualTo("ops");
        assertThat(loaded.task().start()).isEqualTo(start);
        assertThat(ids(list(new RunFilter(null, null, null, RunPurpose.REPLAY)))).hasSize(2);
    }

    private long outbox(String type) {
        return jdbc.sql("select count(*) from platform.outbox where type = ?")
                .param(type)
                .query(Long.class)
                .single();
    }

    private static Run replayOf(RunId repeated, RunStart start) {
        var id = newId();
        return Run.createReplay(
                id,
                new RunTask(new WorkItemId(id.value()), "implement", "coder", "demo", "Do it", null, start),
                version(),
                repeated,
                "ops");
    }

    // ----

    private RunTrace trace(RunId id) {
        DomainQueryResponse<RunTrace> response = queries.push(new FindRunTraceQuery(id));
        return response.getResponse();
    }

    private static RunId newId() {
        return new RunId(UUID.randomUUID());
    }

    private static AgentVersionNumber version() {
        return AgentVersionNumber.parse("1.0.0");
    }

    private static RunTask task(String role, String repository) {
        return new RunTask(new WorkItemId(UUID.randomUUID()), "implement", role, repository, "Do it");
    }

    private RunId queued(String role, String repository) {
        return save(Run.createNew(newId(), task(role, repository), version()));
    }

    private RunId save(Run run) {
        runs.insertIfAbsent(run);
        return run.id();
    }

    /** Claims the oldest run that can be. */
    private Run claim(Instant now) {
        return runs.updateNextClaimable(
                        now, 3, run -> run.claim(now, now.plus(LEASE), 3, UUID.randomUUID().toString()))
                .orElseThrow();
    }

    /** Each attempt as its number and its start and end in seconds from the first instant. */
    private List<String> attempts(RunId id) {
        return jdbc.sql("""
                        select attempt || ' ' || extract(epoch from claimed_at - ?::timestamptz)::int || ' '
                               || extract(epoch from ended_at - ?::timestamptz)::int
                        from agent_execution.run_attempt where run_id = ? order by attempt""")
                .params(Timestamp.from(T0), Timestamp.from(T0), id.value())
                .query(String.class)
                .list();
    }

    private static ModelUsage usage(String cost) {
        return new ModelUsage("claude-opus-5-5", 1, 0, 0, 0, 1, cost == null ? null : new BigDecimal(cost));
    }

    private static NewArtifact report(WorkItemId work, RunId run, int attempt) {
        return new NewArtifact(
                UUID.randomUUID(), work, "implement", "report", "1.0.0", run, attempt, Map.of(),
                "{\"output\":\"done\",\"defectsFound\":false}".getBytes(StandardCharsets.UTF_8));
    }

    private static NewArtifact change(WorkItemId work, RunId run, int attempt) {
        return new NewArtifact(
                UUID.randomUUID(), work, "implement", "change-set", "2.0.0", run, attempt,
                Map.of("baseCommit", "0123456789012345678901234567890123456789", "threeWay", "false"),
                "diff".getBytes(StandardCharsets.UTF_8));
    }

    private RunPage list(RunFilter filter) {
        return list(filter, null);
    }

    private RunPage list(RunFilter filter, String before) {
        DomainQueryResponse<RunPage> response = queries.push(new FindRunsQuery(filter, before));
        return response.getResponse();
    }

    private static List<RunId> ids(RunPage page) {
        return page.runs().stream().map(RunSummary::runId).map(RunId::new).toList();
    }
}
