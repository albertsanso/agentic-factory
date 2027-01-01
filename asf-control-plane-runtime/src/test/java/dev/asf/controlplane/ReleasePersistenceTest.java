package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.workmanagement.core.domain.port.ProductionRepository;
import dev.asf.changedelivery.core.domain.model.PackFile;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseContents;
import dev.asf.changedelivery.core.domain.model.ReleaseDraft;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.model.Statement;
import dev.asf.changedelivery.core.domain.port.AuditPackRepository;
import dev.asf.changedelivery.core.domain.port.ReleaseDraftRepository;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.changedelivery.core.ReleaseTags;
import dev.asf.changedelivery.core.application.tagrelease.TagReleaseCommand;
import dev.asf.changedelivery.core.application.tagrelease.TagReleaseCommandHandler;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.model.ReleaseSubmission;
import dev.asf.changedelivery.core.domain.model.SignOff;
import dev.asf.platform.kernel.WorkflowRef;
import java.util.Optional;
import org.springframework.transaction.support.TransactionTemplate;
import dev.asf.changedelivery.core.domain.model.Deployment;
import dev.asf.changedelivery.core.domain.port.DeploymentRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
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

/** Releases in the database. */
@SpringBootTest(properties = {
    "asf.outbox.poll-interval=PT1H",
    "asf.agents-dir=../config/agents",
    "asf.policies-dir=../config/policies",
    "asf.quality-file=../config/quality.yaml"
})
class ReleasePersistenceTest {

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
    private ReleaseRepository releases;

    @Autowired
    private JdbcClient jdbc;

    private static final Instant AT = Instant.parse("2026-01-01T00:00:00Z");

    private static Release release(String project, int number, String version) {
        return Release.prepare(
                project, number, version, List.of(ReleaseRange.unread("api", "acme/api", "aaa", null)), "ann", AT);
    }

    private int published(String project) {
        return jdbc.sql("select count(*) from platform.outbox where type like ? and payload::text like ?")
                .params("%ReleaseRequested", "%" + project + "%")
                .query(Integer.class)
                .single();
    }

    @Test
    void storesOneOfTwoReleasesPreparedAtOnce() throws Exception {
        try (var threads = Executors.newFixedThreadPool(2)) {
            var stored = threads.invokeAll(List.<Callable<Boolean>>of(
                            () -> releases.insert(release("at-once", 1, "1.0.0")),
                            () -> releases.insert(release("at-once", 2, "1.1.0"))))
                    .stream()
                    .map(future -> {
                        try {
                            return future.get();
                        } catch (Exception e) {
                            throw new IllegalStateException(e);
                        }
                    })
                    .toList();

            assertThat(stored).containsExactlyInAnyOrder(true, false);
        }
        assertThat(releases.all("at-once")).hasSize(1);
        assertThat(published("at-once")).isEqualTo(1);
    }

    @Test
    void keepsAVersionForOneReleaseThatWasNotCancelled() {
        assertThat(releases.insert(release("versions", 1, "1.0.0"))).isTrue();
        var first = releases.find("versions", 1).orElseThrow();
        first.cancel(false, "ann");
        assertThat(releases.update(first)).isTrue();

        assertThat(releases.insert(release("versions", 2, "1.0.0"))).isTrue();
    }

    @Test
    void readsWhatItStoredAndTakesAChangeOnlyOfTheRevisionThatWasRead() {
        releases.insert(release("revisions", 1, "1.0.0"));
        var one = releases.find("revisions", 1).orElseThrow();
        var other = releases.find("revisions", 1).orElseThrow();
        var work = new ReleaseContents.Work(new WorkItemId(UUID.randomUUID()), 3, "https://pr/3", List.of("bbb"));
        var statement = new Statement(UUID.randomUUID(), "ann", AT, "Checked", List.of("outside:ccc"));

        assertThat(one.read(List.of(one.ranges().getFirst()
                        .read("aaa", "bbb", new ReleaseContents(List.of(work), List.of(), List.of())))))
                .isTrue();
        assertThat(one.state(statement)).isTrue();
        assertThat(releases.update(one)).isTrue();
        assertThat(other.readAgain(Map.of("api", "ddd"), "ann")).isTrue();

        assertThat(releases.update(other)).isFalse();
        var stored = releases.find("revisions", 1).orElseThrow();
        assertThat(stored.revision()).isEqualTo(2);
        assertThat(stored.reading()).isFalse();
        assertThat(stored.ranges()).isEqualTo(one.ranges());
        assertThat(stored.statements()).containsExactly(statement);
        // The refused change publishes nothing.
        assertThat(published("revisions")).isEqualTo(1);
    }

    @Autowired
    private TransactionTemplate transactions;

    /** The relay handles each event in a transaction, and tags of several repositories are stored one by one in it. */
    @Test
    void storesTheTagOfEachRepositoryAlsoInsideTheTransactionOfAnEvent() {
        var ranges = List.of(
                ReleaseRange.unread("api", "acme/api", "aaa", null),
                ReleaseRange.unread("web", "acme/web", "aaa", null));
        var release = Release.prepare("tags", 1, "1.0", ranges, "ann", AT);
        release.read(ranges.stream()
                .map(range -> range.read("aaa", "bbb", new ReleaseContents(List.of(), List.of(), List.of())))
                .toList());
        release.submit(new ReleaseSubmission(
                "digest", new WorkflowRef("signed", "1.0.0"), List.of("release-manager"), false, false, "ann", AT,
                List.of()));
        release.decide(new SignOff("release-manager", "bea", true, null, AT, null));
        releases.insert(release);
        var platform = new ReleaseTags(null, null) {
            @Override
            public String name(String repository, String version) {
                return "v" + version;
            }

            @Override
            public Optional<String> create(ReleaseRange range, String name, String message) {
                return Optional.empty();
            }
        };

        transactions.executeWithoutResult(_ ->
                new TagReleaseCommandHandler(releases, platform).handle(new TagReleaseCommand("tags", 1)));

        var stored = releases.find("tags", 1).orElseThrow();
        assertThat(stored.state()).isEqualTo(ReleaseState.RELEASED);
        assertThat(stored.ranges()).extracting(ReleaseRange::tag).containsExactly("v1.0", "v1.0");
    }

    @Autowired
    private DeploymentRepository deployments;

    @Test
    void storesADeploymentThatIsKnownTwiceOnce() {
        var release = release("deployed", 1, "1.0.0");

        assertThat(deployments.add(Deployment.of(release, "api", "production", AT, null, 7L, null))).isTrue();
        assertThat(deployments.add(Deployment.of(release, "api", "production", AT.plusSeconds(1), null, 7L, null)))
                .isFalse();
        assertThat(deployments.add(Deployment.of(release, "api", "production", AT, "https://shop", null, "ann")))
                .isTrue();
        assertThat(deployments.add(Deployment.of(release, "api", "production", AT, null, null, "bob"))).isFalse();

        assertThat(deployments.of("deployed", 1)).extracting(Deployment::reportedBy).containsExactlyInAnyOrder(
                null, "ann");
        assertThat(deployments.platformIds("api")).containsExactly(7L);
    }

    @Test
    void aDeploymentThatNoReleaseClaimsIsStoredOnceAndClaimedOnce() {
        var commit = "a".repeat(40);
        var first = Deployment.unclaimed("unclaimed", commit, "production", AT, null, 9L, null);
        assertThat(deployments.add(first)).isTrue();
        assertThat(deployments.add(Deployment.unclaimed("unclaimed", commit, "production", AT, null, 9L, null)))
                .isFalse();
        var later = Deployment.unclaimed("unclaimed", commit, "production", AT.plusSeconds(60), null, null, "ann");
        assertThat(deployments.add(later)).isTrue();
        assertThat(deployments.add(Deployment.unclaimed(
                        "unclaimed", commit, "production", AT.plusSeconds(60), null, null, "bob")))
                .isFalse();
        assertThat(deployments.before(later)).hasValueSatisfying(one -> assertThat(one.id()).isEqualTo(first.id()));

        var release = release("claiming", 1, "1.0.0");
        var claimed = deployments.find(first.id()).orElseThrow();
        var again = deployments.find(first.id()).orElseThrow();
        claimed.claimedBy(release);
        again.claimedBy(release);
        assertThat(deployments.claim(claimed)).isTrue();
        assertThat(deployments.claim(again)).isFalse();

        assertThat(deployments.of("claiming", 1)).extracting(Deployment::commit).containsExactly(commit);
        assertThat(deployments.unclaimed("unclaimed", commit)).extracting(Deployment::id)
                .containsExactly(later.id());
    }

    @Autowired
    private ProductionRepository production;

    @Test
    void aReleaseAddsItsVersionToWorkThatWasDeployedBefore() {
        var item = new WorkItemId(UUID.randomUUID());
        var from = Instant.parse("2031-01-01T00:00:00Z");
        production.record(List.of(item), null, from.plusSeconds(10));
        production.record(List.of(item), "1.0.0", from.plusSeconds(20));
        production.record(List.of(item), null, from.plusSeconds(5));

        assertThat(production.deployed(from, from.plusSeconds(60)))
                .containsExactly(new ProductionRepository.Produced(item, from.plusSeconds(5)));
    }

    @Autowired
    private ReleaseDraftRepository drafts;

    @Test
    void keepsOneRunningDraftOfAReleaseAndEndsItOnce() {
        var first = ReleaseDraft.requested(UUID.randomUUID(), "drafts", 1, "ann", AT);
        assertThat(drafts.insert(first)).isTrue();
        assertThat(drafts.insert(ReleaseDraft.requested(UUID.randomUUID(), "drafts", 1, "bob", AT))).isFalse();
        var named = new WorkItemId(UUID.randomUUID());

        assertThat(drafts.end(first.ready("Notes", List.of(named)))).isTrue();
        assertThat(drafts.end(first.failed("Too late"))).isFalse();

        assertThat(drafts.find(first.id())).contains(first.ready("Notes", List.of(named)));
        var second = ReleaseDraft.requested(UUID.randomUUID(), "drafts", 1, "bob", AT.plusSeconds(1));
        assertThat(drafts.insert(second)).isTrue();
        assertThat(drafts.latest("drafts", 1)).contains(second);
    }

    @Autowired
    private AuditPackRepository packs;

    @Test
    void refusesToChangeOrRemoveAFileOfAnAuditPack() {
        var pack = UUID.randomUUID();
        packs.add(pack, "packs", 1, List.of(
                new PackFile("manifest.json", "{}".getBytes(StandardCharsets.UTF_8)),
                new PackFile("notes.txt", "Notes".getBytes(StandardCharsets.UTF_8))));

        for (var statement : List.of(
                "update change_delivery.audit_pack_file set content = ''::bytea",
                "delete from change_delivery.audit_pack_file",
                "truncate change_delivery.audit_pack_file")) {
            assertThatThrownBy(() -> jdbc.sql(statement).update())
                    .as(statement)
                    .hasStackTraceContaining("cannot be changed or deleted");
        }
        assertThat(packs.names(pack)).containsExactly("manifest.json", "notes.txt");
        assertThat(packs.read(pack, "notes.txt")).hasValueSatisfying(
                content -> assertThat(content).asString(StandardCharsets.UTF_8).isEqualTo("Notes"));
    }
}
