package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.orchestrator.dbos.AbandonedTransitions;
import dev.asf.orchestrator.dbos.FailedTransitions;
import dev.asf.platform.messaging.Lease;
import dev.dbos.transact.DBOS;
import dev.dbos.transact.StartWorkflowOptions;
import dev.dbos.transact.config.DBOSConfig;
import dev.dbos.transact.workflow.Workflow;
import dev.dbos.transact.workflow.WorkflowState;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Several control planes on one database, and what becomes of the workflows of one that is lost. */
class ReplicationTest {

    /** What a transition is here: a step that has an effect, idempotent as those of the factory are. */
    public interface Transition {
        void perform(String id, String workItemId) throws Exception;
    }

    private static final Duration ABANDONED_AFTER = Duration.ofMillis(500);

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    private static final AtomicInteger databases = new AtomicInteger();

    private String url;
    private final List<DBOS> replicas = new ArrayList<>();
    private final Set<String> effects = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final List<String> finished = new CopyOnWriteArrayList<>();
    private final CountDownLatch released = new CountDownLatch(1);

    @TempDir
    Path directory;

    @BeforeAll
    static void startDatabase() {
        POSTGRES.start();
    }

    @AfterAll
    static void stopDatabase() {
        POSTGRES.stop();
    }

    /** An empty one for each test. */
    @BeforeEach
    void createDatabase() {
        var name = "test" + databases.incrementAndGet();
        JdbcClient.create(new DriverManagerDataSource(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()))
                .sql("create database " + name)
                .update();
        url = "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432) + "/" + name;
    }

    @AfterEach
    void stop() {
        released.countDown();
        replicas.forEach(DBOS::shutdown);
    }

    @Test
    void twoReplicasThatStartAtOnceOnAnEmptyDatabasePublishEachDefinitionOnce() throws Exception {
        var identities = Identities.in(directory);
        var together = new CyclicBarrier(2);
        // Two processes have a logging system each, and here they share one: it is set up before they start together.
        var logging = new Semaphore(1);
        Callable<ConfigurableApplicationContext> start = () -> {
            logging.acquire();
            return new SpringApplicationBuilder(ControlPlaneApplication.class)
                    .initializers(_ -> {
                        logging.release();
                        try {
                            together.await();
                        } catch (Exception e) {
                            throw new IllegalStateException(e);
                        }
                    })
                    .run(identities.and(arguments()));
        };
        try (var threads = Executors.newFixedThreadPool(2)) {
            var starting = List.of(threads.submit(start), threads.submit(start));
            try (var first = starting.get(0).get();
                    var second = starting.get(1).get()) {
                assertThat(first.isRunning()).isTrue();
                assertThat(second.isRunning()).isTrue();

                var jdbc = first.getBean(JdbcClient.class);
                for (var published : Map.of(
                                "project_workflow.workflow_definition", "name, version",
                                "governance.policy_version", "version",
                                "agent_execution.agent_version", "role, version",
                                "knowledge.artifact_type", "type, version")
                        .entrySet()) {
                    var counts = jdbc.sql("select count(*) as all_rows, count(distinct (" + published.getValue()
                                    + ")) as versions from " + published.getKey())
                            .query((row, _) -> List.of(row.getLong(1), row.getLong(2)))
                            .single();
                    assertThat(counts.get(0)).as(published.getKey()).isPositive().isEqualTo(counts.get(1));
                }
                // Each process has a lease holder of its own.
                assertThat(first.getBean(Lease.class).hold("a test", Duration.ofMinutes(1))).isTrue();
                assertThat(second.getBean(Lease.class).hold("a test", Duration.ofMinutes(1))).isFalse();
            }
        }
    }

    @Test
    void aWorkflowOfAnExecutorThatDoesNotComeBackIsCompletedByAnother() throws Exception {
        var entered = new CountDownLatch(1);
        var lost = replica("lost", entered, true);
        start(lost, "event");
        entered.await();
        lost.dbos().shutdown();
        replicas.remove(lost.dbos());

        var other = replica("other", new CountDownLatch(1), false);
        assertThat(state(other, "event")).isEqualTo(WorkflowState.PENDING);
        waitForLimit();
        transitions(other, 5).takeOver();

        await(() -> state(other, "event") == WorkflowState.SUCCESS);
        assertThat(finished).containsExactly("other");
        assertThat(effects).containsExactly("event");
    }

    @Test
    void aSlowWorkflowThatIsTakenOverTakesEffectOnce() throws Exception {
        var entered = new CountDownLatch(1);
        var slow = replica("slow", entered, true);
        start(slow, "event");
        entered.await();
        var other = replica("other", new CountDownLatch(1), true);
        waitForLimit();
        transitions(other, 5).takeOver();
        // Claimed by either of the two, as both poll the queue, while the first execution is still in its step.
        await(() -> other.dbos().getWorkflowStatus("event").orElseThrow().startedAt() != null);

        released.countDown();

        await(() -> state(other, "event") == WorkflowState.SUCCESS);
        // The first execution may still be on its way to the checkpoint that is refused.
        Thread.sleep(500);
        assertThat(finished).hasSize(1);
        assertThat(effects).containsExactly("event");
        assertThat(other.dbos().listWorkflowSteps("event")).hasSize(2);
    }

    @Test
    void aWorkflowThatNeverEndsIsGivenUpListedAndRetried() throws Exception {
        var replica = replica("only", new CountDownLatch(1), true);
        start(replica, "event");
        var transitions = transitions(replica, 2);
        var failed = new FailedTransitions(replica.dbos(), "9");

        await(() -> {
            transitions.takeOver();
            return state(replica, "event") == WorkflowState.CANCELLED;
        });
        assertThat(effects).isEmpty();
        assertThat(failed.list()).singleElement().satisfies(transition -> {
            assertThat(transition.id()).isEqualTo("event");
            assertThat(transition.workItemId()).isEqualTo("work item of event");
            assertThat(transition.error()).contains("taken over 2 times");
        });

        // Nobody takes it over again.
        waitForLimit();
        transitions.takeOver();
        assertThat(state(replica, "event")).isEqualTo(WorkflowState.CANCELLED);

        released.countDown();
        assertThat(failed.retry("event", "ann")).isEqualTo(FailedTransitions.Retry.STARTED);

        await(() -> state(replica, "event-retry") == WorkflowState.SUCCESS);
        assertThat(finished).containsExactly("only");
        assertThat(effects).hasSize(1);
        assertThat(failed.list()).isEmpty();
        assertThat(failed.retry("event", "ann")).isEqualTo(FailedTransitions.Retry.NOT_FAILED);
    }

    @ParameterizedTest
    @CsvSource({
        "abandoned-after, 0s, asf.transitions.abandoned-after must be above zero",
        "max-takeovers, 0, asf.transitions.max-takeovers must be above zero",
        "sweep-interval, -1s, asf.transitions.sweep-interval must be above zero"
    })
    void doesNotStartWithALimitThatIsNotAboveZero(String setting, String value, String message) {
        var identities = Identities.in(directory);

        assertThatThrownBy(() -> new SpringApplicationBuilder(ControlPlaneApplication.class)
                        .run(identities.and(arguments("--asf.transitions." + setting + "=" + value)))
                        .close())
                .hasStackTraceContaining(message);
    }

    @Test
    void theExecutorIsNamedAfterTheHostUnlessTheOperatorNamesIt() throws Exception {
        assertThat(executorId(Map.of())).isEqualTo("local");
        assertThat(executorId(Map.of("HOSTNAME", "3f2a"))).isEqualTo("3f2a");
        assertThat(executorId(Map.of("HOSTNAME", "3f2a", "ASF_EXECUTOR_ID", "asf-1"))).isEqualTo("asf-1");
    }

    private static String executorId(Map<String, Object> variables) throws Exception {
        var environment = new StandardEnvironment();
        var sources = environment.getPropertySources();
        sources.forEach(source -> sources.remove(source.getName()));
        sources.addLast(new SystemEnvironmentPropertySource("variables", variables));
        new YamlPropertySourceLoader()
                .load("application", new ClassPathResource("application.yaml"))
                .forEach(sources::addLast);
        return environment.getProperty("dbos.executor-id");
    }

    private String[] arguments(String... more) {
        var arguments = new ArrayList<>(List.of(
                "--server.port=0",
                "--spring.datasource.url=" + url,
                "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword(),
                "--asf.workflows-dir=../config/workflows",
                "--asf.agents-dir=../config/agents",
                "--asf.suites-dir=../config/suites",
                "--asf.policies-dir=../config/policies",
                "--asf.quality-file=../config/quality.yaml"));
        arguments.addAll(List.of(more));
        return arguments.toArray(String[]::new);
    }

    private record Replica(DBOS dbos, Transition transition) {}

    /** A process with an executor ID. With {@code blocks}, its step waits until the test releases it. */
    private Replica replica(String name, CountDownLatch entered, boolean blocks) {
        var dbos = new DBOS(DBOSConfig.defaults("asf-control-plane")
                .withDatabaseUrl(url)
                .withDbUser(POSTGRES.getUsername())
                .withDbPassword(POSTGRES.getPassword())
                .withAppVersion("9")
                .withExecutorId(name));
        var transition = dbos.registerProxy(Transition.class, new Transition() {
            @Override
            @Workflow(name = "transition")
            public void perform(String id, String workItemId) throws Exception {
                dbos.runStep(
                        () -> {
                            entered.countDown();
                            if (blocks) {
                                released.await();
                            }
                            effects.add(id);
                        },
                        "effect");
                dbos.runStep(() -> finished.add(name), "finish");
            }
        });
        dbos.launch();
        replicas.add(dbos);
        return new Replica(dbos, transition);
    }

    private static void start(Replica replica, String id) {
        replica.dbos()
                .startWorkflow(
                        () -> replica.transition().perform(id, "work item of " + id),
                        new StartWorkflowOptions().withWorkflowId(id));
    }

    private static AbandonedTransitions transitions(Replica replica, int maxTakeovers) {
        return new AbandonedTransitions(replica.dbos(), "9", ABANDONED_AFTER, maxTakeovers, Clock.systemUTC());
    }

    private static WorkflowState state(Replica replica, String id) {
        return replica.dbos().getWorkflowStatus(id).orElseThrow().status();
    }

    private static void waitForLimit() throws InterruptedException {
        Thread.sleep(ABANDONED_AFTER.plusMillis(200));
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        var deadline = Instant.now().plusSeconds(30);
        while (!condition.getAsBoolean()) {
            assertThat(Instant.now()).as("in time").isBefore(deadline);
            Thread.sleep(100);
        }
    }
}
