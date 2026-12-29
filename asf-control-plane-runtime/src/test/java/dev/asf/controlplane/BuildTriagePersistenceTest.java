package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.changedelivery.core.domain.model.BuildFailure;
import dev.asf.changedelivery.core.domain.model.BuildState;
import dev.asf.changedelivery.core.domain.model.FailedCheck;
import dev.asf.changedelivery.core.domain.port.BuildFailureRepository;
import dev.asf.changedelivery.core.domain.model.BuildDiagnosis;
import dev.asf.changedelivery.core.domain.model.DiagnosedBuild;
import dev.asf.changedelivery.core.domain.model.DiagnosisState;
import dev.asf.changedelivery.core.domain.port.DiagnosisRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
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

/** What the factory keeps about builds, in the database. */
@SpringBootTest(properties = {
    "asf.outbox.poll-interval=PT1H",
    "asf.agents-dir=../config/agents",
    "asf.policies-dir=../config/policies",
    "asf.quality-file=../config/quality.yaml"
})
class BuildTriagePersistenceTest {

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
    private BuildFailureRepository failures;

    @Autowired
    private DiagnosisRepository diagnoses;

    @Autowired
    private JdbcClient jdbc;

    private static final Instant AT = Instant.parse("2026-01-01T00:00:00Z");

    private static BuildFailure repeating(String commit, Instant at) {
        return BuildFailure.repeating(
                "acme/demo", commit, List.of(new FailedCheck("test", "https://ci/1"), new FailedCheck("lint", null)), at);
    }

    private int published(String type, String commit) {
        return jdbc.sql("select count(*) from platform.outbox where type like ? and payload::text like ?")
                .params("%" + type, "%" + commit + "%")
                .query(Integer.class)
                .single();
    }

    @Test
    void aFailureIsReadBackAsStoredAndOnlyOnceInserted() {
        var commit = UUID.randomUUID().toString();

        assertThat(failures.insert(repeating(commit, AT))).isTrue();
        assertThat(failures.insert(repeating(commit, AT))).isFalse();

        var stored = failures.find("acme/demo", commit).orElseThrow();
        assertThat(stored.state()).isEqualTo(BuildState.REPEATING);
        assertThat(stored.foundAt()).isEqualTo(AT);
        assertThat(stored.judgedAt()).isNull();
        assertThat(stored.checks())
                .containsExactly(new FailedCheck("test", "https://ci/1"), new FailedCheck("lint", null));
        assertThat(published("BuildRepeated", commit)).isEqualTo(1);

        assertThat(failures.update("acme/demo", commit, failure -> failure.passed(AT.plusSeconds(60)))).isTrue();
        assertThat(failures.update("acme/demo", commit, failure -> failure.passed(AT.plusSeconds(90)))).isFalse();
        assertThat(failures.find("acme/demo", commit).orElseThrow().judgedAt()).isEqualTo(AT.plusSeconds(60));
        assertThat(published("BuildJudged", commit)).isEqualTo(1);
    }

    @Test
    void oldFailuresGoUnlessTheirCommitIsStillFollowed() {
        var old = UUID.randomUUID().toString();
        var followed = UUID.randomUUID().toString();
        failures.insert(repeating(old, AT));
        failures.insert(repeating(followed, AT));
        jdbc.sql("""
                        insert into change_delivery.change_set
                            (work_item_id, run_id, repository, branch, status, created_at, seen_head, number, url)
                        values (?, ?, 'demo', 'asf/x', 'OPEN', now(), ?, 1, 'u')""")
                .params(UUID.randomUUID(), UUID.randomUUID(), followed)
                .update();

        failures.removeFoundBefore(AT.plusSeconds(1));

        assertThat(failures.find("acme/demo", old)).isEmpty();
        assertThat(failures.find("acme/demo", followed)).isPresent();
    }

    @Test
    void onlyOneUnfinishedDiagnosisOfAPullRequestAndOfABranchIsStored() {
        var github = "acme/" + UUID.randomUUID();
        var first = BuildDiagnosis.ofPullRequest(new WorkItemId(UUID.randomUUID()), "demo", github, 7, "u", "c1", AT);
        assertThat(diagnoses.insertUnlessInProgress(first)).isEmpty();
        assertThat(diagnoses.insertUnlessInProgress(
                        BuildDiagnosis.ofPullRequest(new WorkItemId(UUID.randomUUID()), "demo", github, 7, "u", "c2", AT)))
                .contains(first.workItemId());
        var branch = BuildDiagnosis.ofBranch(new WorkItemId(UUID.randomUUID()), "demo", github, "main", "c3", "c0", AT);
        assertThat(diagnoses.insertUnlessInProgress(branch)).isEmpty();
        assertThat(diagnoses.insertUnlessInProgress(BuildDiagnosis.ofBranch(
                        new WorkItemId(UUID.randomUUID()), "demo", github, "main", "c4", null, AT)))
                .contains(branch.workItemId());

        var build = new DiagnosedBuild(
                true, List.of(new DiagnosedBuild.Check("test", null, "1 failed", "log")), List.of("lint"),
                List.of(new DiagnosedBuild.Commit("c3", "Break it", "alice")), null, null, "alice");
        assertThat(diagnoses.update(branch.workItemId(), d -> d.prepared(build), () -> {})).isTrue();
        var stored = diagnoses.find(branch.workItemId()).orElseThrow();
        assertThat(stored.build()).isEqualTo(build);
        assertThat(stored.state()).isEqualTo(DiagnosisState.PREPARED);
        assertThat(stored.number()).isNull();

        assertThat(diagnoses.update(first.workItemId(), BuildDiagnosis::withdraw, () -> {})).isTrue();
        assertThat(diagnoses.insertUnlessInProgress(
                        BuildDiagnosis.ofPullRequest(new WorkItemId(UUID.randomUUID()), "demo", github, 7, "u", "c5", AT)))
                .isEmpty();
    }
}
