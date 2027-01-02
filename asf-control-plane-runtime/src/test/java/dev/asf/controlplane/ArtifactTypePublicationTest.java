package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationListener;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Starts the control plane several times on one database, with other artifact types each time. */
class ArtifactTypePublicationTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @TempDir
    Path directory;

    @TempDir
    static Path identities;

    /** How often a web server started. */
    private int ports;

    @BeforeAll
    static void startDatabase() {
        POSTGRES.start();
    }

    @AfterAll
    static void stopDatabase() {
        POSTGRES.stop();
    }

    @Test
    void publishesTheShippedTypesAndStopsTheStartOnAWrongOrChangedOne() throws Exception {
        for (var type : List.of("report", "change-set", "legacy-report")) {
            write(type + "/1.0.0.json", Files.readString(Path.of("../config/artifact-types", type, "1.0.0.json")));
        }
        // What the shipped agents and the factory itself produce besides.
        for (var type : List.of("report/2.0.0.json", "report/3.0.0.json", "report/4.0.0.json", "check-report/1.0.0.json",
                "specification/1.0.0.json", "plan/1.0.0.json", "task-change-set/1.0.0.json",
                "scope-proposal/1.0.0.json", "diagnosis/1.0.0.json", "incident-report/1.0.0.json", "release-notes/1.0.0.json")) {
            write(type, Files.readString(Path.of("../config/artifact-types", type)));
        }
        var broken = write("extra/1.0.0.json", "{\"type\": 5}");

        assertThatThrownBy(this::start).hasStackTraceContaining(broken + ": not a JSON Schema");
        assertThat(ports).isZero();
        assertThat(publishedIfMigrated()).isEmpty();

        Files.writeString(broken, "{\"type\": \"object\"}");
        write("extra/not-a-version.txt", "x");
        assertThatThrownBy(this::start).hasStackTraceContaining("a version of a type is a file such as 1.0.0.json");
        Files.delete(directory.resolve("extra/not-a-version.txt"));

        start();
        assertThat(published())
                .containsExactly(
                        "change-set@1.0.0",
                        "check-report@1.0.0",
                        "diagnosis@1.0.0",
                        "extra@1.0.0",
                        "incident-report@1.0.0",
                        "legacy-report@1.0.0",
                        "plan@1.0.0",
                        "release-notes@1.0.0",
                        "report@1.0.0",
                        "report@2.0.0",
                        "report@3.0.0",
                        "report@4.0.0",
                        "scope-proposal@1.0.0",
                        "specification@1.0.0",
                        "task-change-set@1.0.0");

        write("report/1.1.0.json", "{\"type\": \"object\"}");
        Files.writeString(broken, "{\"type\": \"string\"}");
        assertThatThrownBy(this::start).hasStackTraceContaining("extra@1.0.0 is published with other content");
        assertThat(ports).isOne();

        Files.writeString(broken, "{\"type\": \"object\"}");
        start();
        assertThat(ports).isEqualTo(2);
        assertThat(published()).contains("report@1.1.0");
    }

    private void start() {
        ApplicationListener<WebServerInitializedEvent> listener = _ -> ports++;
        new SpringApplicationBuilder(ControlPlaneApplication.class)
                .listeners(listener)
                .run(Identities.in(identities).and(
                        "--server.port=0",
                        "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                        "--spring.datasource.username=" + POSTGRES.getUsername(),
                        "--spring.datasource.password=" + POSTGRES.getPassword(),
                        "--asf.workflows-dir=../config/workflows",
                        "--asf.agents-dir=../config/agents",
                        "--asf.artifact-types-dir=" + directory,
                        "--asf.policies-dir=../config/policies",
                        "--asf.quality-file=../config/quality.yaml"))
                .close();
    }

    private Path write(String name, String content) throws IOException {
        var file = directory.resolve(name);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content);
    }

    private static List<String> publishedIfMigrated() {
        try {
            return published();
        } catch (SQLException e) {
            return List.of();
        }
    }

    private static List<String> published() throws SQLException {
        try (var connection = DriverManager.getConnection(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                var statement = connection.createStatement();
                var rows = statement.executeQuery(
                        "select type || '@' || version from knowledge.artifact_type order by type, version")) {
            var published = new ArrayList<String>();
            while (rows.next()) {
                published.add(rows.getString(1));
            }
            return published;
        }
    }
}
