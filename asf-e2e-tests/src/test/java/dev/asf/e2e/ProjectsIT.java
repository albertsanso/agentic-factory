package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.e2e.Factory.Service;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * Two teams share one factory: {@code shop} with the repository {@code demo}, a low risk class and a short workflow, and
 * {@code payments} with {@code pr}, a stricter one. Sandboxes are real; Claude and GitHub are fake.
 */
class ProjectsIT {

    private static FakeClaude claude;
    private static Factory factory;

    @TempDir
    static Path directory;

    @BeforeAll
    static void setUpProjects() throws Exception {
        claude = new FakeClaude();
        factory = new Factory(claude.url(), directory);
        factory.start();
        setUp(Map.of(
                "key", "shop",
                "name", "Shop",
                "riskClass", "low",
                "workflow", "simple@1.1.0",
                "repositories", List.of("demo"),
                "members", List.of("e2e-requester", "e2e-code-owner", "e2e-lead"),
                "approvers", Map.of("code-owner", List.of("e2e-code-owner"), "security", List.of("e2e-lead")),
                "workItemBudgetUsd", 12));
        setUp(Map.of(
                "key", "payments",
                "name", "Payments",
                "riskClass", "medium",
                "workflow", "simple@1.2.0",
                "repositories", List.of("pr"),
                "members", List.of("e2e-committer", "e2e-security"),
                "approvers", Map.of("code-owner", List.of("e2e-committer"), "security", List.of("e2e-security")),
                "approvals", Map.of("security", 2),
                "runBudgetUsd", 3));
    }

    @AfterAll
    static void stopFactory() {
        if (factory != null) {
            factory.close();
        }
        if (claude != null) {
            claude.close();
        }
    }

    @Test
    void eachIntentFollowsTheWorkflowTheBudgetAndTheApproversOfItsProject() {
        var requester = as(factory.requesterToken());
        var operator = factory.api();
        var shop = submit(requester, "demo", "Greet the customers of the shop");
        var payments = submit(operator, "pr", "Pull request intent: greet those who pay");

        var ofShop = awaitGate(shop);
        assertThat(get(operator, "/work-items/" + shop).path("workflow").asString()).isEqualTo("simple@1.1.0");
        assertThat(get(operator, "/work-items/" + shop).path("project").asString()).isEqualTo("shop");
        assertThat(budget(shop)).isEqualTo("12 5");
        assertThat(ofShop.path("requiredRoles").toString()).isEqualTo("[\"code-owner\"]");

        var ofPayments = awaitGate(payments);
        assertThat(get(operator, "/work-items/" + payments).path("workflow").asString()).isEqualTo("simple@1.2.0");
        assertThat(budget(payments)).isEqualTo("30 3");
        assertThat(get(operator, "/work-items/" + payments + "/risk").path("riskClass").asString()).isEqualTo("medium");
        // The policy asks for security from tier 3 on, and the project from tier 2 on.
        assertThat(ofPayments.path("tier").asInt()).isEqualTo(2);
        assertThat(ofPayments.path("requiredRoles").toString()).isEqualTo("[\"code-owner\",\"security\"]");

        // Each has the role that the other gate asks for, and is no member there.
        assertThat(approve(factory.committerToken(), ofShop, "code-owner")).isEqualTo(404);
        assertThat(approve(factory.approverToken("code-owner"), ofPayments, "code-owner")).isEqualTo(404);
        assertThat(approve(factory.leadToken(), ofPayments, "security")).isEqualTo(404);
        // An operator sees both and has no approver role in either.
        assertThat(approve(factory.operatorToken(), ofShop, "code-owner")).isEqualTo(403);

        assertThat(approve(factory.approverToken("code-owner"), ofShop, "code-owner")).isEqualTo(200);
        awaitStatus(shop, "DONE");
        assertThat(approve(factory.committerToken(), ofPayments, "code-owner")).isEqualTo(200);
        assertThat(get(operator, "/work-items/" + payments).path("status").asString()).isEqualTo("AWAITING_APPROVAL");
        assertThat(approve(factory.approverToken("security"), ofPayments, "security")).isEqualTo(200);
        awaitStatus(payments, "IN_REVIEW");
        cancel(payments);
    }

    @Test
    void aMemberOfOneProjectSeesNothingOfTheOther() {
        var requester = as(factory.requesterToken());
        var item = submit(factory.api(), "pr", "Pull request intent: hidden from the shop");
        awaitGate(item);

        var unknown = java.util.UUID.randomUUID().toString();
        for (var part : List.of("", "/changes", "/usage", "/budget", "/risk", "/reports", "/gates", "/verifications")) {
            assertThat(answer(requester, item, part)).as(part).isEqualTo(answer(requester, unknown, part));
            assertThat(answer(as(factory.approverToken("security")), item, part))
                    .as(part)
                    .startsWith("200 ")
                    .isNotEqualTo(answer(requester, unknown, part));
        }
        for (var action : List.of("cancel", "pause", "retry")) {
            assertThat(status(requester, "POST", "/work-items/" + item + "/" + action)).as(action).isEqualTo(404);
        }
        assertThat(get(factory.api(), "/work-items/" + item).path("status").asString()).isEqualTo("AWAITING_APPROVAL");

        assertThat(get(requester, "/work-items?limit=100").toString()).doesNotContain(item, "payments");
        assertThat(get(requester, "/work-items?project=payments").path("items").isEmpty()).isTrue();
        assertThat(get(requester, "/repositories").toString()).isEqualTo("[\"demo\",\"notes\"]");
        assertThat(get(requester, "/projects").path("projects")).extracting(project -> project.path("key").asString())
                .containsExactly("shop");
        assertThat(status(requester, "GET", "/projects/payments")).isEqualTo(404);
        assertThat(get(as(factory.leadToken()), "/gates").toString()).doesNotContain(item);

        // As for a repository that nobody configured.
        assertThat(refusal(requester, "pr")).contains("'pr' is not configured");
        assertThat(refusal(requester, "pr").replace("'pr'", "'nowhere'")).isEqualTo(refusal(requester, "nowhere"));
        cancel(item);
    }

    private static void setUp(Map<String, Object> project) {
        factory.api().post().uri("/projects").body(project).retrieve().toBodilessEntity();
    }

    private static RestClient as(String token) {
        return factory.client(Service.CONTROL_PLANE)
                .defaultHeaders(headers -> headers.setBearerAuth(token))
                .build();
    }

    private static String submit(RestClient user, String repository, String text) {
        return user.post().uri("/intents").body(Map.of("repository", repository, "text", text))
                .retrieve().body(JsonNode.class).path("id").asString();
    }

    private static String refusal(RestClient user, String repository) {
        return user.post().uri("/intents").body(Map.of("repository", repository, "text", "Do it"))
                .exchange((_, response) -> response.getStatusCode().value() + " "
                        + new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8));
    }

    private static JsonNode get(RestClient user, String path) {
        return user.get().uri(path).retrieve().body(JsonNode.class);
    }

    /** Status and body of one of the paths below a work item, without its ID and the time. */
    private static String answer(RestClient user, String item, String part) {
        return user.get().uri("/work-items/" + item + part)
                .exchange((_, response) -> response.getStatusCode().value() + " "
                        + new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8))
                .replace(item, "ID")
                .replaceAll("\"timestamp\":\"[^\"]*\"", "");
    }

    private static int status(RestClient user, String method, String path) {
        return user.method(org.springframework.http.HttpMethod.valueOf(method)).uri(path)
                .exchange((_, response) -> response.getStatusCode().value());
    }

    private static int approve(String token, JsonNode gate, String role) {
        return as(token).post().uri("/gates/{id}/approve", gate.path("id").asString())
                .body(Map.of("role", role, "change", gate.path("change").asString()))
                .exchange((_, response) -> response.getStatusCode().value());
    }

    /** Of the work item and of each run. */
    private static String budget(String item) {
        var budget = get(factory.api(), "/work-items/" + item + "/budget");
        return budget.path("workItemBudgetUsd").asInt() + " " + budget.path("runBudgetUsd").asInt();
    }

    private static JsonNode awaitGate(String item) {
        return await().atMost(Duration.ofSeconds(180)).until(
                () -> get(factory.api(), "/work-items/" + item + "/gates").valueStream()
                        .filter(gate -> gate.path("status").asString().equals("OPEN"))
                        .findFirst()
                        .orElse(null),
                gate -> gate != null);
    }

    private static void awaitStatus(String item, String status) {
        await().atMost(Duration.ofSeconds(120)).until(() ->
                get(factory.api(), "/work-items/" + item).path("status").asString().equals(status));
    }

    private static void cancel(String item) {
        factory.api().post().uri("/work-items/{id}/cancel", item).retrieve().toBodilessEntity();
    }
}
