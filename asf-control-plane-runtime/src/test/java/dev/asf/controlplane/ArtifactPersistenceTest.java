package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.knowledge.core.domain.model.Artifact;
import dev.asf.knowledge.core.domain.port.ArtifactContent;
import dev.asf.knowledge.core.domain.port.ArtifactRepository;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** An artifact, its content and its event are written together, or not at all. */
class ArtifactPersistenceTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    private static final WorkItemId WORK_ITEM = new WorkItemId(new UUID(0, 1));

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
    void writesTheArtifactItsContentAndItsEventTogetherOrNotAtAll() {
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
            var repository = context.getBean(ArtifactRepository.class);
            var contents = context.getBean(ArtifactContent.class);
            var transaction = context.getBean(TransactionTemplate.class);
            var jdbc = context.getBean(JdbcClient.class);
            var bytes = "{\"output\":\"x\",\"defectsFound\":false}".getBytes(StandardCharsets.UTF_8);
            var artifact = artifact(new UUID(1, 1), 1, bytes);

            assertThatThrownBy(() -> transaction.executeWithoutResult(_ -> {
                        assertThat(repository.add(artifact, bytes)).isTrue();
                        throw new IllegalStateException("The transaction fails after the write");
                    }))
                    .hasMessage("The transaction fails after the write");

            assertThat(count(jdbc, "knowledge.artifact")).isZero();
            assertThat(contents.get(artifact.sha256())).isEmpty();
            assertThat(events(jdbc)).isZero();

            assertThat(add(transaction, repository, artifact, bytes)).isTrue();

            assertThat(count(jdbc, "knowledge.artifact")).isOne();
            assertThat(contents.get(artifact.sha256())).hasValueSatisfying(
                    stored -> assertThat(stored).isEqualTo(bytes));
            assertThat(events(jdbc)).isOne();
            assertThat(repository.find(artifact.id()))
                    .hasValueSatisfying(found -> assertThat(found.attributes()).containsEntry("k", "v"));

            // The same id, and another id that wants the same version, store nothing.
            assertThat(add(transaction, repository, artifact, bytes)).isFalse();
            assertThat(add(transaction, repository, artifact(new UUID(1, 2), 1, bytes), bytes)).isFalse();
            assertThat(count(jdbc, "knowledge.artifact")).isOne();
            assertThat(events(jdbc)).isOne();

            // Equal content of another version is kept once.
            assertThat(add(transaction, repository, artifact(new UUID(1, 3), 2, bytes), bytes)).isTrue();
            assertThat(count(jdbc, "knowledge.artifact")).isEqualTo(2);
            assertThat(count(jdbc, "knowledge.artifact_content")).isOne();
            assertThat(repository.latestVersion(WORK_ITEM, "implement", "report")).isEqualTo(2);
        }
    }

    private static boolean add(
            TransactionTemplate transaction, ArtifactRepository repository, Artifact artifact, byte[] content) {
        return Boolean.TRUE.equals(transaction.execute(_ -> repository.add(artifact, content)));
    }

    private static Artifact artifact(UUID id, int version, byte[] content) {
        return Artifact.store(
                id,
                WORK_ITEM,
                "implement",
                "report",
                version,
                new RunId(new UUID(2, 1)),
                1,
                "1.0.0",
                dev.asf.knowledge.core.Sha256.of(content),
                content.length,
                Map.of("k", "v"));
    }

    private static long count(JdbcClient jdbc, String table) {
        return jdbc.sql("select count(*) from " + table).query(Long.class).single();
    }

    private static long events(JdbcClient jdbc) {
        return jdbc.sql("select count(*) from platform.outbox where type = 'ArtifactStored'")
                .query(Long.class)
                .single();
    }
}
