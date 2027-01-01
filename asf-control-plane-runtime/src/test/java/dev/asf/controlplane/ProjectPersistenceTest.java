package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.AutomaticMerge;
import dev.asf.projectworkflow.core.domain.model.IterationSettings;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectBudget;
import dev.asf.projectworkflow.core.domain.model.ProjectDraft;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.model.ProjectSettings;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowDifference;
import dev.asf.projectworkflow.core.domain.model.WorkflowPublication;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowPublications;
import dev.asf.projectworkflow.core.domain.port.WorkflowPublications.Outcome;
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
    void automaticMergingComesBackAndRowsFromBeforeHaveNone() {
        projects.add(Project.createNew(
                ONE, settings("api").withAutomaticMerge(new AutomaticMerge(1, 25)), "olga"));
        jdbc.sql("""
                        insert into project_workflow.project
                            (key, name, risk_class, workflow_name, workflow_version, revision)
                        values ('two', 'Two', 'high', 'simple', '2.0.0', 1)""")
                .update();

        var one = projects.find(ONE).orElseThrow();
        assertThat(one.settings().automaticMerge()).isEqualTo(new AutomaticMerge(1, 25));
        assertThat(projects.find(TWO).orElseThrow().settings().automaticMerge()).isNull();

        one.change(settings("api"), "olga");
        assertThat(projects.update(one)).isEqualTo(Saved.SAVED);
        assertThat(projects.find(ONE).orElseThrow().settings().automaticMerge()).isNull();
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
    void publishingStoresTheVersionTheProjectAndTheEventTogetherOrNothing() throws Exception {
        var publications = context.getBean(WorkflowPublications.class);
        var definitions = context.getBean(WorkflowDefinitionRepository.class);
        var simple = definitions.find(new WorkflowRef("simple", "2.0.0")).orElseThrow();
        projects.add(Project.createNew(ONE, settings("a"), "olga"));
        var events = events();
        jdbc.sql("""
                insert into project_workflow.workflow_draft
                    (name, base_name, base_version, content, projects, revision, changed_by, changed_at)
                values ('team', 'simple', '2.0.0', '{"stages":[]}', '{one}', 1, 'olga', now())""")
                .update();

        // The project changed after it was read.
        var stale = projects.find(ONE).orElseThrow();
        var meanwhile = projects.find(ONE).orElseThrow();
        meanwhile.change(settings("b"), "oscar");
        assertThat(projects.update(meanwhile)).isEqualTo(Saved.SAVED);
        assertThat(publications.publish(as(simple, "1.0.1000"), publication("1.0.1000"), 1, List.of(move(stale))))
                .isEqualTo(Outcome.PROJECT_CHANGED);
        assertThat(definitions.find(new WorkflowRef("team", "1.0.1000"))).isEmpty();
        assertThat(jdbc.sql("select count(*) from project_workflow.workflow_draft").query(Long.class).single())
                .isEqualTo(1L);
        assertThat(events()).isEqualTo(events + 1);

        var current = projects.find(ONE).orElseThrow();
        assertThat(publications.publish(as(simple, "1.0.1000"), publication("1.0.1000"), 1, List.of(move(current))))
                .isEqualTo(Outcome.STORED);
        assertThat(projects.find(ONE).orElseThrow().settings().workflow().toString()).isEqualTo("team@1.0.1000");
        // The number is taken, and the next one is free.
        assertThat(publications.publish(as(simple, "1.0.1000"), publication("1.0.1000"), 1, List.of()))
                .isEqualTo(Outcome.VERSION_TAKEN);
        jdbc.sql("""
                insert into project_workflow.workflow_draft
                    (name, base_name, base_version, content, projects, revision, changed_by, changed_at)
                values ('team', 'team', '1.0.1000', '{"stages":[]}', '{}', 1, 'olga', now())""")
                .update();
        assertThat(publications.publish(as(simple, "1.0.1001"), publication("1.0.1001"), 1, List.of()))
                .isEqualTo(Outcome.STORED);
        // Two at the same moment: one gets the number, and the other is told to take the next one.
        jdbc.sql("""
                insert into project_workflow.workflow_draft
                    (name, base_name, base_version, content, projects, revision, changed_by, changed_at)
                values ('team', 'team', '1.0.1001', '{"stages":[]}', '{}', 1, 'olga', now())""")
                .update();
        Callable<Outcome> publish =
                () -> publications.publish(as(simple, "1.0.1002"), publication("1.0.1002"), 1, List.of());
        try (var threads = Executors.newFixedThreadPool(2)) {
            var first = threads.submit(publish);
            var second = threads.submit(publish);
            assertThat(List.of(first.get(), second.get()))
                    .containsExactlyInAnyOrder(Outcome.STORED, Outcome.VERSION_TAKEN);
        }
        removeProjects();
    }

    private static Project move(Project project) {
        project.change(project.settings().withWorkflow(new WorkflowRef("team", "1.0.1000")), "olga");
        return project;
    }

    private static WorkflowDefinition as(WorkflowDefinition definition, String version) {
        return new WorkflowDefinition(
                new WorkflowRef("team", version), definition.stages(), definition.result(), definition.feedbackTo(),
                definition.iterations());
    }

    private static WorkflowPublication publication(String version) {
        return new WorkflowPublication(
                new WorkflowRef("team", version), new WorkflowRef("simple", "2.0.0"), null, null, "olga",
                Instant.now(), "r", new WorkflowDifference(List.of(), List.of()), null, null, null);
    }

    private static long events() {
        return jdbc.sql("select count(*) from platform.outbox").query(Long.class).single();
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
