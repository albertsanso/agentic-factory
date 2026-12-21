package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.e2e.Factory.Service;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * The review stages and the checks of {@code simple@1.2.0} in the running factory, with a stub in place of the
 * scanners. The real image of the scanners is covered by {@code ScannerIT}.
 */
class VerificationIT {

    private static FakeClaude claude;
    private static Factory factory;

    @TempDir
    static Path repositories;

    private static RestClient http;

    @BeforeAll
    static void startFactory() throws Exception {
        claude = new FakeClaude();
        factory = new Factory(claude.url(), repositories);
        factory.start();
        http = factory.api();
    }

    @AfterAll
    static void stopFactory() {
        if (factory != null) {
            factory.close();
        }
        claude.close();
    }

    @Test
    void theCoderCorrectsAFindingOfTheReviewer() throws SQLException {
        var item = submit("demo", "Finding intent: greet", null);

        awaitDone(item);

        assertThat(roles(item))
                .containsExactly("coder", "tester", "reviewer", "coder", "tester", "reviewer", "security");
        assertThat(statuses(item)).containsExactly("PASSED", "FAILED", "PASSED", "PASSED", "PASSED");
    }

    @Test
    void whatAReviewerEditsIsNotPartOfTheChange() {
        var item = submit("demo", "Meddling intent: greet", null);

        awaitDone(item);

        var patch = http.get().uri("/work-items/{id}/changes", item).retrieve().body(String.class);
        assertThat(patch).contains("+++ b/greet.sh").doesNotContain("meddled");
        // Neither reviewing stage stored a change, so what the Tester left is byte for byte what follows.
        assertThat(changeStages(item)).containsExactlyInAnyOrder("implement", "test");
    }

    @Test
    void aCredentialOpensNoPullRequestUntilAnotherPersonAcceptsItsFinding() {
        var item = submit("pr", "Credential intent: greet", factory.leadToken());

        awaitStatus(item, "BLOCKED", 180);

        int pullRequest = http.get().uri("/work-items/{id}/pull-request", item)
                .exchange((_, response) -> response.getStatusCode().value());
        assertThat(pullRequest).isEqualTo(404);
        var verifications = http.get().uri("/work-items/{id}/verifications", item).retrieve().body(JsonNode.class);
        var finding = verifications.path(verifications.size() - 1).path("findings").path(0);
        assertThat(finding.path("check").asString()).isEqualTo("secrets");
        var fingerprint = finding.path("fingerprint").asString();

        // The requester has the role, and is refused all the same.
        assertThat(accept(item, fingerprint, factory.leadToken())).isEqualTo(403);
        assertThat(accept(item, fingerprint, factory.approverToken("security"))).isEqualTo(204);
        http.post().uri("/work-items/{id}/retry", item).retrieve().toBodilessEntity();

        var gate = await().atMost(Duration.ofSeconds(120))
                .until(
                        () -> http.get().uri("/work-items/{id}/gates", item).retrieve().body(JsonNode.class),
                        gates -> gates.size() > 0)
                .path(0);
        assertThat(gate.path("evidence").toString()).contains("accepted by e2e-security: An example value");
    }

    @Test
    void aControlPlaneThatDiesDuringACheckRunsItAgainAndTheWorkGoesOnOnce() throws Exception {
        var item = submit("demo", "Slow intent: greet", null);
        await().atMost(Duration.ofSeconds(60)).until(() -> statuses(item).contains("RUNNING"));

        factory.kill(Service.CONTROL_PLANE);
        factory.start(Service.CONTROL_PLANE);

        awaitDone(item);
        assertThat(roles(item)).containsExactly("coder", "tester", "reviewer", "security");
        assertThat(statuses(item)).containsExactly("PASSED", "PASSED", "PASSED");
    }

    private static int accept(String item, String fingerprint, String token) {
        return factory.client(Service.CONTROL_PLANE)
                .build()
                .post()
                .uri("/work-items/{id}/accepted-findings", item)
                .header("Authorization", "Bearer " + token)
                .body(Map.of("fingerprint", fingerprint, "reason", "An example value"))
                .exchange((_, response) -> response.getStatusCode().value());
    }

    private static String submit(String repository, String text, String token) {
        var request = http.post().uri("/intents");
        if (token != null) {
            request.headers(headers -> headers.setBearerAuth(token));
        }
        return request.body(Map.of("repository", repository, "text", text))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
    }

    private static void awaitDone(String id) {
        await().atMost(Duration.ofSeconds(200))
                .until(
                        () -> {
                            var item = http.get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class);
                            if (item.path("status").asString().equals("AWAITING_APPROVAL")) {
                                factory.approve(id);
                            }
                            return item;
                        },
                        item -> item.path("status").asString().equals("DONE"));
    }

    private static void awaitStatus(String id, String status, int seconds) {
        await().atMost(Duration.ofSeconds(seconds))
                .until(() -> http.get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class)
                        .path("status").asString().equals(status));
    }

    private static List<String> roles(String item) throws SQLException {
        return column("select agent_role from agent_execution.run where work_item_id = ?::uuid order by requested_at",
                item);
    }

    private static List<String> statuses(String item) throws SQLException {
        return column("select status from quality.verification where work_item_id = ?::uuid order by requested_at",
                item);
    }

    private static List<String> changeStages(String item) {
        try {
            return column("""
                    select stage from knowledge.artifact
                    where work_item_id = ?::uuid and type = 'change-set'""", item);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> column(String query, String item) throws SQLException {
        try (var connection = factory.database();
                var statement = connection.prepareStatement(query)) {
            statement.setString(1, item);
            try (var rows = statement.executeQuery()) {
                var values = new ArrayList<String>();
                while (rows.next()) {
                    values.add(rows.getString(1));
                }
                return values;
            }
        }
    }
}
