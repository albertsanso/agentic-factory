package dev.asf.controlplane;

import dev.asf.changedelivery.api.PullRequestMerged;
import dev.asf.governance.core.domain.model.AutomaticMergeSwitch;
import dev.asf.governance.core.domain.model.MergeSample;
import dev.asf.governance.core.domain.port.AutomaticMergeSwitchRepository;
import dev.asf.governance.core.domain.port.MergeSampleRepository;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.changedelivery.core.domain.model.BuildDiagnosis;
import dev.asf.changedelivery.core.domain.model.BuildFailure;
import dev.asf.changedelivery.core.domain.model.DiagnosedBuild;
import dev.asf.changedelivery.core.domain.model.FailedCheck;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseContents;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.model.ReleaseSubmission;
import dev.asf.changedelivery.core.domain.model.SignOff;
import dev.asf.changedelivery.core.domain.model.Statement;
import dev.asf.changedelivery.core.domain.port.BuildFailureRepository;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.changedelivery.core.domain.port.DiagnosisRepository;
import dev.asf.governance.core.domain.model.ActorSource;
import dev.asf.governance.core.domain.model.AuditEntry;
import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.port.AuditEntryRepository;
import dev.asf.governance.core.domain.port.PolicyRepository;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectBudget;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.model.ProjectSettings;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
    void anAnswerGivenInAnIssueIsAnActionOfThePersonWithoutItsText() throws InterruptedException {
        var users = Identities.in(identities);
        users.addUser("requester", "requester");
        try (var context = new SpringApplicationBuilder(ControlPlaneApplication.class)
                .run(users.and(
                        "--server.port=0",
                        "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                        "--spring.datasource.username=" + POSTGRES.getUsername(),
                        "--spring.datasource.password=" + POSTGRES.getPassword(),
                        "--asf.outbox.poll-interval=PT0.1S",
                        "--asf.workflows-dir=../config/workflows",
                        "--asf.agents-dir=../config/agents",
                        "--asf.artifact-types-dir=../config/artifact-types",
                        "--asf.policies-dir=../config/policies",
                        "--asf.quality-file=../config/quality.yaml"))) {
            var workItems = context.getBean(dev.asf.workmanagement.core.domain.port.WorkItemRepository.class);
            var intake = context.getBean(dev.asf.workmanagement.api.IntentIntake.class);
            var intent = dev.asf.workmanagement.core.domain.model.Intent.createNew(
                    "issue", "requester", "answered", "Add it", java.time.Instant.now());
            var id = new dev.asf.platform.kernel.WorkItemId(java.util.UUID.randomUUID());
            var workItem = dev.asf.workmanagement.core.domain.model.WorkItem.createForIssue(
                    id, intent, "default", new dev.asf.platform.kernel.WorkflowRef("simple", "2.0.0"));
            workItems.create(intent, workItem);
            var run = new dev.asf.platform.kernel.RunId(java.util.UUID.randomUUID());
            workItems.update(id, found -> {
                found.enterStage("specify", run, found.runId());
                found.block(found.runId(), "Which one?");
            });
            var question = workItems.find(id).orElseThrow().openQuestion();

            assertThat(intake.answer(id, "requester", question, "SECRET answer"))
                    .isEqualTo(dev.asf.workmanagement.api.IntentIntake.Answered.TAKEN);

            var jdbc = context.getBean(JdbcClient.class);
            var sql = "select count(*) from governance.audit_entry where type = 'WorkItemActionTaken' "
                    + "and actor = 'requester' and work_item_id = :id";
            var entries = 0L;
            for (var attempt = 0; attempt < 100 && entries == 0; attempt++) {
                Thread.sleep(100);
                entries = jdbc.sql(sql).param("id", id.value()).query(Long.class).single();
            }
            assertThat(entries).isEqualTo(1);
            assertThat(jdbc.sql("select count(*) from governance.audit_entry e where e::text like '%SECRET%'")
                            .query(Long.class)
                            .single())
                    .isZero();
        }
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
    void automaticMergesTheSwitchAndReviewsAreRecordedWithoutReasonOrDescription() {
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
            var switches = context.getBean(AutomaticMergeSwitchRepository.class);
            var samples = context.getBean(MergeSampleRepository.class);
            var outbox = context.getBean(dev.asf.platform.messaging.Outbox.class);
            var transaction = context.getBean(TransactionTemplate.class);
            var jdbc = context.getBean(JdbcClient.class);
            var id = new WorkItemId(UUID.randomUUID());

            var stop = AutomaticMergeSwitch.stop(
                    switches.latest().map(AutomaticMergeSwitch::sequence).orElse(0) + 1, "guard", Instant.now());
            assertThat(switches.add(stop)).isTrue();
            assertThat(switches.add(stop.lift("olga", "SECRET reason", Instant.now()))).isTrue();
            transaction.executeWithoutResult(_ -> outbox.append(new PullRequestMerged(
                    id, "abc", "asf[bot]", true,
                    new PullRequestMerged.Grounds("head", 0, "1.1.0", List.of("test")))));
            samples.insertIfAbsent(MergeSample.draw(id, "default", "ann", "abc", Instant.now(), true));
            samples.update(id, sample -> sample.review(
                    "bob", java.util.Set.of("code-owner"), "abc", true, "SECRET description", Instant.now()));

            var merged = jdbc.sql("""
                            select actor, detail from governance.audit_entry
                            where type = 'PullRequestMerged' and work_item_id = ?""")
                    .param(id.value())
                    .query()
                    .singleRow();
            assertThat(merged.get("actor")).isNull();
            assertThat(merged.get("detail").toString())
                    .contains("\"automatic\":\"true\"", "\"policyVersion\":\"1.1.0\"", "\"checks\":\"test\"");
            assertThat(jdbc.sql("""
                                    select type || ' ' || actor from governance.audit_entry
                                    where type in ('AutomaticMergingStopped', 'AutomaticMergingResumed', 'MergeReviewed')
                                    order by seq""")
                            .query(String.class)
                            .list())
                    .containsExactly(
                            "AutomaticMergingStopped guard", "AutomaticMergingResumed olga", "MergeReviewed bob");
            assertThat(jdbc.sql("select count(*) from governance.audit_entry e where e::text like '%SECRET%'")
                            .query(Long.class)
                            .single())
                    .isZero();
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
                    List.of(new Policy(next, active.rules(), active.approvals(), active.classes(), active.examples())), Instant.now());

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

    @Test
    void aProjectLeavesEachChangedSettingWithItsOldAndNewValue() {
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
            var projects = context.getBean(ProjectRepository.class);
            var key = new ProjectKey("shop");
            projects.add(Project.createNew(key, settings("low", "ann"), "olga"));
            var project = projects.find(key).orElseThrow();
            project.change(settings("high", "bob"), "guard");
            projects.update(project);

            var stored = context.getBean(JdbcClient.class)
                    .sql("""
                            select type, actor, actor_source, work_item_id, detail from governance.audit_entry
                            where type in ('ProjectSetUp', 'ProjectChanged') order by seq""")
                    .query()
                    .listOfRows();
            assertThat(stored).extracting(row -> row.get("actor")).containsExactly("olga", "guard");
            assertThat(stored).allMatch(row -> row.get("work_item_id") == null && row.get("actor_source").equals("API"));
            assertThat(stored.getFirst().get("detail").toString())
                    .contains("\"project\":\"shop\"", "\"riskClass.to\":\"low\"");
            assertThat(stored.getLast().get("detail").toString())
                    .contains(
                            "\"riskClass.from\":\"low\",\"riskClass.to\":\"high\"",
                            "\"approvers.from\":\"code-owner: ann\",\"approvers.to\":\"code-owner: bob\"")
                    .doesNotContain("repositories");
        }
    }

    @Test
    void aCampaignLeavesWhoActedAndItsFiguresAndNoTextOfItsBriefOrReasons() {
        try (var context = new SpringApplicationBuilder(ControlPlaneApplication.class)
                .run(Identities.in(identities).and(
                        "--server.port=0",
                        "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                        "--spring.datasource.username=" + POSTGRES.getUsername(),
                        "--spring.datasource.password=" + POSTGRES.getPassword(),
                        "--asf.campaigns.interval=PT1H",
                        "--asf.campaigns.search-interval=PT1H",
                        "--asf.workflows-dir=../config/workflows",
                        "--asf.agents-dir=../config/agents",
                        "--asf.artifact-types-dir=../config/artifact-types",
                        "--asf.policies-dir=../config/policies",
                        "--asf.quality-file=../config/quality.yaml"))) {
            var campaigns = context.getBean(dev.asf.workmanagement.core.domain.port.CampaignRepository.class);
            var id = UUID.randomUUID();
            var campaign = dev.asf.workmanagement.core.domain.model.Campaign.create(
                    id,
                    new dev.asf.workmanagement.core.domain.model.Campaign.Description(
                            "SECRET title", "SECRET instructions", List.of("SECRET criterion"),
                            new dev.asf.workmanagement.core.domain.model.SearchCriterion.Text("SECRET", List.of()),
                            null, null, null),
                    new dev.asf.workmanagement.core.domain.model.CampaignLimits(3, 10, 30),
                    List.of(
                            dev.asf.workmanagement.core.domain.model.CampaignMember.of("a", true),
                            dev.asf.workmanagement.core.domain.model.CampaignMember.of("b", true)),
                    "olga",
                    Instant.parse("2026-12-19T10:00:00Z"));
            campaign.choose(Set.of("a", "b"), Set.of("a"));
            campaign.start("olga", Instant.parse("2026-12-19T10:00:00Z"));
            campaigns.save(campaign);
            var running = campaigns.find(id).orElseThrow();
            running.stop(
                    dev.asf.workmanagement.core.domain.model.StopCause.FAILURES, null, "SECRET reason",
                    new dev.asf.workmanagement.core.domain.model.Campaign.Figures(1, 2, java.math.BigDecimal.ONE));
            campaigns.save(running);
            var stopped = campaigns.find(id).orElseThrow();
            stopped.resume("olga", "SECRET resume", java.math.BigDecimal.ONE, Set.of("a"));
            stopped.leaveOut("b", "olga");
            stopped.end("olga", false);
            campaigns.save(stopped);

            var jdbc = context.getBean(JdbcClient.class);
            org.awaitility.Awaitility.await().untilAsserted(() -> {
                var stored = jdbc.sql("""
                                select type, actor, actor_source, detail from governance.audit_entry
                                where type like 'Campaign%' order by seq""")
                        .query()
                        .listOfRows();
                assertThat(stored).extracting(row -> row.get("type"))
                        .containsExactlyInAnyOrder("CampaignStarted", "CampaignStopped", "CampaignResumed",
                                "CampaignRepositoryLeftOut", "CampaignEnded");
                assertThat(stored).noneMatch(row -> row.get("detail").toString().contains("SECRET"));
                var stop = stored.stream().filter(row -> row.get("type").equals("CampaignStopped")).findFirst();
                assertThat(stop.orElseThrow().get("actor")).isNull();
                assertThat(stop.orElseThrow().get("detail").toString())
                        .contains("\"cause\":\"FAILURES\"", "\"failed\":\"1\"", "\"ended\":\"2\"");
            });
        }
    }

    @Test
    void aBuildAndItsDiagnosisLeaveTheCommitAndNothingOfAnyOutput() {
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
            var commit = "c" + UUID.randomUUID();
            var failures = context.getBean(BuildFailureRepository.class);
            failures.insert(BuildFailure.repeating(
                    "acme/demo", commit, List.of(new FailedCheck("test", "https://ci/SECRET")), Instant.now()));
            failures.update("acme/demo", commit, failure -> failure.broke(true, Instant.now()));
            var diagnoses = context.getBean(DiagnosisRepository.class);
            var id = new WorkItemId(UUID.randomUUID());
            diagnoses.insertUnlessInProgress(BuildDiagnosis.ofBranch(
                    id, "demo", "acme/demo", "main", commit, null, Instant.now()));
            diagnoses.update(id, diagnosis -> diagnosis.prepared(new DiagnosedBuild(
                    true, List.of(new DiagnosedBuild.Check("test", null, "SECRET summary", "SECRET log")), List.of(),
                    List.of(), null, null, null)), () -> {});
            diagnoses.update(id, diagnosis -> diagnosis.posted(null, "https://x/comment"), () -> {});

            var jdbc = context.getBean(JdbcClient.class);
            // The journal is written from the events, which are delivered after the transaction.
            var deadline = Instant.now().plusSeconds(30);
            var types = List.<String>of();
            while (types.size() < 4 && Instant.now().isBefore(deadline)) {
                types = jdbc.sql("select type from governance.audit_entry where detail like ? or work_item_id = ?")
                        .params("%" + commit + "%", id.value())
                        .query(String.class)
                        .list();
            }
            assertThat(types)
                    .containsExactlyInAnyOrder("BuildRepeated", "BuildJudged", "DiagnosisPrepared", "DiagnosisPosted");
            assertThat(jdbc.sql("select detail from governance.audit_entry").query(String.class).list())
                    .noneMatch(detail -> detail.contains("SECRET"));
        }
    }

    @Test
    void aSignedReleaseLeavesItsStepsAndNoTextOfAnybody() {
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
            var releases = context.getBean(ReleaseRepository.class);
            var project = "p" + UUID.randomUUID().toString().substring(0, 8);
            var at = Instant.now();
            releases.insert(Release.prepare(
                    project, 1, "1.0", List.of(ReleaseRange.unread("api", "acme/api", "aaa", null)), "ann", at));
            var release = releases.find(project, 1).orElseThrow();
            release.read(List.of(release.ranges().getFirst()
                    .read("aaa", "bbb", new ReleaseContents(List.of(), List.of(), List.of()))));
            release.state(new Statement(UUID.randomUUID(), "eve", at, "SECRET statement", List.of("outside:api:bbb")));
            release.note("SECRET notes", "ann");
            release.submit(new ReleaseSubmission(
                    "the-digest", new WorkflowRef("signed", "1.0.0"), List.of("qa-lead"), false, false, "ann", at,
                    List.of()));
            release.decide(new SignOff("qa-lead", "cal", true, "SECRET comment", at, null));
            releases.update(release);

            var jdbc = context.getBean(JdbcClient.class);
            var deadline = Instant.now().plusSeconds(30);
            var types = List.<String>of();
            while (types.size() < 7 && Instant.now().isBefore(deadline)) {
                types = jdbc.sql("select type from governance.audit_entry where detail like ? and type like 'Release%'")
                        .param("%" + project + "%")
                        .query(String.class)
                        .list();
            }
            assertThat(types).contains(
                    "ReleasePrepared", "ReleaseStatementMade", "ReleaseChanged", "ReleaseSubmitted",
                    "ReleaseDecided", "ReleaseSigned");
            context.getBean(dev.asf.changedelivery.core.domain.port.DeploymentRepository.class)
                    .add(dev.asf.changedelivery.core.domain.model.Deployment.of(
                            release, "api", "production", at, null, null, "pipeline"));
            var reported = Instant.now().plusSeconds(30);
            var deployments = List.<String>of();
            while (deployments.isEmpty() && Instant.now().isBefore(reported)) {
                deployments = jdbc.sql(
                                "select detail from governance.audit_entry where detail like ? and type = ?")
                        .params("%" + project + "%", "DeploymentRecorded")
                        .query(String.class)
                        .list();
            }
            assertThat(deployments).singleElement().asString().contains("production", "reported");
            var details = jdbc.sql("select detail from governance.audit_entry where detail like ?")
                    .param("%" + project + "%")
                    .query(String.class)
                    .list();
            assertThat(details).noneMatch(detail -> detail.contains("SECRET"));
            assertThat(details).anyMatch(detail -> detail.contains("the-digest") && detail.contains("qa-lead"));
        }
    }

    private static ProjectSettings settings(String riskClass, String approver) {
        return new ProjectSettings(
                "Shop", riskClass, new WorkflowRef("simple", "2.0.0"), Set.of("demo"), Set.of("ann", "bob"),
                Map.of("code-owner", Set.of(approver)), Map.of(), ProjectBudget.DEFAULTS);
    }

    private static AuditEntry entry(String type) {
        return AuditEntry.record(
                UUID.randomUUID(), Instant.parse("2026-12-19T10:00:00Z"), type, WORK_ITEM, null, "ann", ActorSource.API, java.util.Map.of("k", "v"));
    }
}
