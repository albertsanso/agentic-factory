package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.IterationSettings;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectBudget;
import dev.asf.projectworkflow.core.domain.model.ProjectDraft;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.model.ProjectSettings;
import dev.asf.projectworkflow.core.domain.port.ProjectDraftRepository;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository.Saved;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** What the database promises about projects, also to two people at once. */
class ProjectPersistenceTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    private static final ProjectKey ONE = new ProjectKey("one");
    private static final ProjectKey TWO = new ProjectKey("two");

    @TempDir
    static Path identities;

    private static ConfigurableApplicationContext context;
    private static ProjectRepository projects;
    private static JdbcClient jdbc;

    @BeforeAll
    static void start() {
        POSTGRES.start();
        startControlPlane();
    }

    private static void startControlPlane() {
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
        projects = context.getBean(ProjectRepository.class);
        jdbc = context.getBean(JdbcClient.class);
    }

    @AfterAll
    static void stop() {
        context.close();
        POSTGRES.stop();
    }

    @AfterEach
    void removeProjects() {
        jdbc.sql("truncate project_workflow.project cascade").update();
    }

    @Test
    void aProjectComesBackAsItWas() {
        var settings = new ProjectSettings(
                "One", "high", new WorkflowRef("simple", "2.0.0"), Set.of("api", "app"), Set.of("ann", "bob"),
                Map.of("code-owner", Set.of("ann", "bob"), "security", Set.of("bob")),
                Map.of("security", new RiskTier(2)), new ProjectBudget(new BigDecimal("12.50"), null),
                new IterationSettings(2, new BigDecimal(60), new BigDecimal("800.50"), 180, null));
        assertThat(projects.add(Project.createNew(ONE, settings, "olga"))).isEqualTo(Saved.SAVED);

        assertThat(projects.find(ONE).orElseThrow().settings()).isEqualTo(settings);
        assertThat(projects.find(ONE).orElseThrow().revision()).isEqualTo(1);
        assertThat(projects.findByRepository("app").orElseThrow().key()).isEqualTo(ONE);
        assertThat(projects.findByRepository("other")).isEmpty();
        assertThat(projects.ofMember("ann")).containsExactly(ONE);
        assertThat(projects.ofMember("carol")).isEmpty();
        assertThat(projects.all()).hasSize(1);
    }

    @Test
    void aRepositoryBelongsToOneProjectAndARefusalStoresNothing() {
        var before = eventsOfTwo();
        projects.add(Project.createNew(ONE, settings("api"), "olga"));

        assertThat(projects.add(Project.createNew(ONE, settings("app"), "olga"))).isEqualTo(Saved.KEY_TAKEN);
        assertThat(projects.add(Project.createNew(TWO, settings("aaa", "api"), "olga")))
                .isEqualTo(Saved.REPOSITORY_TAKEN);
        assertThat(projects.find(TWO)).isEmpty();
        assertThat(projects.findByRepository("aaa")).isEmpty();
        assertThat(eventsOfTwo()).isEqualTo(before);

        projects.add(Project.createNew(TWO, settings("aaa"), "olga"));
        var two = projects.find(TWO).orElseThrow();
        two.change(settings("aaa", "api"), "olga");
        assertThat(projects.update(two)).isEqualTo(Saved.REPOSITORY_TAKEN);
        assertThat(projects.find(TWO).orElseThrow().settings()).isEqualTo(settings("aaa"));
        assertThat(projects.find(TWO).orElseThrow().revision()).isEqualTo(1);
    }

    @Test
    void aDraftSurvivesARestartAndEndsWithTheProject() {
        var draft = new ProjectDraft(ONE, "{\"name\":\"One\"}", "olga", Instant.parse("2026-12-24T10:00:00Z"));
        assertThat(context.getBean(ProjectDraftRepository.class).save(draft)).isTrue();

        context.close();
        startControlPlane();

        var drafts = context.getBean(ProjectDraftRepository.class);
        assertThat(drafts.find(ONE)).contains(draft);
        assertThat(drafts.keys()).containsExactly(ONE);
        // Another version replaces it.
        assertThat(drafts.save(new ProjectDraft(ONE, "{}", "oscar", draft.changedAt()))).isTrue();
        assertThat(drafts.find(ONE).orElseThrow().changedBy()).isEqualTo("oscar");

        // A project that is not stored keeps its draft.
        projects.add(Project.createNew(TWO, settings("api"), "olga"));
        assertThat(projects.add(Project.createNew(ONE, settings("api"), "olga"))).isEqualTo(Saved.REPOSITORY_TAKEN);
        assertThat(drafts.find(ONE)).isPresent();
        projects.add(Project.createNew(ONE, settings("app"), "olga"));
        assertThat(drafts.find(ONE)).isEmpty();
        assertThat(drafts.save(draft)).isFalse();
    }

    @Test
    void anOutdatedChangeOverwritesNothing() {
        projects.add(Project.createNew(ONE, settings("api"), "olga"));
        var first = projects.find(ONE).orElseThrow();
        var second = projects.find(ONE).orElseThrow();
        first.change(settings("api", "app"), "olga");
        second.change(settings(), "oscar");

        assertThat(projects.update(first)).isEqualTo(Saved.SAVED);
        assertThat(projects.update(second)).isEqualTo(Saved.OUTDATED);
        assertThat(projects.find(ONE).orElseThrow().settings()).isEqualTo(settings("api", "app"));
        assertThat(projects.find(ONE).orElseThrow().revision()).isEqualTo(2);
    }

    @Test
    void ofTwoAtOnceOneIsRefused() throws Exception {
        for (int round = 0; round < 10; round++) {
            assertThat(atOnce(
                            () -> projects.add(Project.createNew(ONE, settings("a", "b"), "olga")),
                            () -> projects.add(Project.createNew(TWO, settings("a", "b"), "oscar"))))
                    .containsExactlyInAnyOrder(Saved.SAVED, Saved.REPOSITORY_TAKEN);
            var key = projects.all().getFirst().key();
            assertThat(atOnce(() -> changed(key, "c"), () -> changed(key, "d")))
                    .containsExactlyInAnyOrder(Saved.SAVED, Saved.OUTDATED);
            removeProjects();
        }
    }

    @Test
    void aProjectFromBeforeIterationsHasContinuousFlow() {
        // As the previous release inserts it.
        jdbc.sql("""
                        insert into project_workflow.project
                            (key, name, risk_class, workflow_name, workflow_version, revision)
                        values ('one', 'One', 'high', 'simple', '2.0.0', 1)""").update();

        assertThat(projects.find(ONE).orElseThrow().settings().iterations()).isNull();
    }

    @Test
    void workFromBeforeProjectsAndFromThePreviousReleaseIsInTheDefaultOne() {
        var intent = UUID.randomUUID();
        var id = UUID.randomUUID();
        jdbc.sql("""
                        insert into work_management.intent (id, channel, requester, repository, text, received_at)
                        values (?, 'api', 'ann', 'demo', 'Do it', now())""")
                .param(intent)
                .update();
        jdbc.sql("""
                        insert into work_management.work_item (id, intent_id, repository, description, status)
                        values (?, ?, 'demo', 'Do it', 'DONE')""")
                .params(id, intent)
                .update();

        assertThat(jdbc.sql("select project from work_management.work_item where id = ?")
                        .param(id).query(String.class).single()).isEqualTo("default");
    }

    private static long eventsOfTwo() {
        return jdbc.sql("select count(*) from platform.outbox where payload::text like '%\"two\"%'")
                .query(Long.class)
                .single();
    }

    private static final CyclicBarrier TOGETHER = new CyclicBarrier(2);

    private static Saved changed(ProjectKey key, String repository) throws Exception {
        var project = projects.find(key).orElseThrow();
        project.change(settings(repository), "olga");
        TOGETHER.await();
        return projects.update(project);
    }

    private static List<Saved> atOnce(Callable<Saved> one, Callable<Saved> other) throws Exception {
        try (var threads = Executors.newFixedThreadPool(2)) {
            var first = threads.submit(one);
            var second = threads.submit(other);
            return List.of(first.get(), second.get());
        }
    }

    private static ProjectSettings settings(String... repositories) {
        return new ProjectSettings(
                "One", "high", new WorkflowRef("simple", "2.0.0"), Set.of(repositories), Set.of("ann"),
                Map.of("code-owner", Set.of("ann")), Map.of(), ProjectBudget.DEFAULTS);
    }
}
