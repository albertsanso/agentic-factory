package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.e2e.Factory.Service;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * The whole way of the shipped workflow {@code regulated}: a requirement, a signed scope, a signed specification, tasks,
 * a signed change that the policy would let pass, the merge, a release with two signatures, its audit pack and its
 * deployment. Every approval is signed with a password. Only Claude is fake.
 */
class RegulatedIT {

    private static final String PROJECT = "/projects/audited";

    @TempDir
    Path directory;

    private Factory factory;
    private RestClient http;

    @Test
    void aRequirementIsSignedForAtEachStepAndReachesProduction() throws Exception {
        // People sign in the portal, so it has to be served; one page of it is enough for that.
        var portal = Files.createDirectory(directory.resolve("portal"));
        Files.writeString(portal.resolve("index.html"), "<!doctype html><title>Portal</title>");
        var settings = Map.of(Service.CONTROL_PLANE, Map.of(
                "ASF_PORTAL_DIR", portal.toString(),
                "ASF_WORKFLOWS_DIR", Factory.shippedWorkflows().toString()));
        try (var claude = new FakeClaude();
                var started = new Factory(claude.url(), directory, Factory::writeReadme, "test-key", settings)) {
            factory = started;
            factory.start();
            var configured = Files.writeString(
                    directory.resolve("with-production.yaml"),
                    Files.readString(directory.resolve("repositories.yaml")) + """

                            asf.sandbox.repositories.pr.releases.production: production
                            """);
            factory.restart(Service.CONTROL_PLANE, Map.of(
                    "ASF_PORTAL_DIR", portal.toString(),
                    "ASF_WORKFLOWS_DIR", Factory.shippedWorkflows().toString(),
                    "ASF_REPOSITORIES_FILE", configured.toString()));
            http = factory.api();
            var github = factory.github();
            var shop = new Planned(factory, "audited");
            http.post().uri("/projects").body(project()).retrieve().toBodilessEntity();
            var start = github.branch("acme/pr", "main");

            // A requirement, and an iteration whose scope the product owner signs.
            var requirement = shop.write(Planned.story("Documented plan: notes are kept", "AC-1", "AC-2"));
            var iteration = shop.post(shop.owner, "/iterations", Map.of("goal", "Notes")).path("number").asInt();
            shop.commit(iteration, Map.of(requirement, 1));
            var submitted = shop.act(shop.owner, iteration, "submit",
                    Map.of("revision", shop.iteration(iteration).path("revision").asInt()));
            var digest = submitted.path("approval").path("digest").asString();
            var scope = "scope:audited/" + iteration;
            shop.as(factory.approverToken("product-owner"))
                    .post()
                    .uri(PROJECT + "/iterations/{number}/approve", iteration)
                    .body(Map.of(
                            "role", "product-owner", "digest", digest,
                            "signature", sign(factory.approverToken("product-owner"), scope, digest)))
                    .retrieve()
                    .toBodilessEntity();
            shop.act(shop.owner, iteration, "start", Map.of());

            // The work: a signed specification, a plan and its tasks, and a change that a code owner signs.
            var item = shop.awaitWork(requirement, "S1");
            var signedGates = new ArrayList<JsonNode>();
            await().atMost(Duration.ofMinutes(6)).pollInterval(Duration.ofSeconds(1)).until(() -> {
                var shown = shop.item(item);
                assertThat(shown.path("status").asString())
                        .as(shown.path("blockedReason").asString())
                        .isNotEqualTo("BLOCKED");
                for (var gate : http.get().uri("/work-items/{id}/gates", item).retrieve().body(JsonNode.class)) {
                    if (gate.path("status").asString().equals("OPEN")) {
                        approveSigned(gate);
                        signedGates.add(gate);
                    }
                }
                return shown.path("status").asString().equals("IN_REVIEW");
            });
            var gates = http.get().uri("/work-items/{id}/gates", item).retrieve().body(JsonNode.class);
            assertThat(gates).hasSize(2);
            gates.forEach(gate -> assertThat(gate.path("decisions")).isNotEmpty().allSatisfy(
                    decision -> assertThat(decision.path("meaning").asString()).startsWith("I approve")));
            // The policy alone would let a change of this tier pass: the workflow asks a code owner.
            var risk = http.get().uri("/work-items/{id}/risk", item).retrieve().body(JsonNode.class);
            assertThat(risk.path("tier").asInt()).isZero();
            assertThat(http.get().uri("/work-items/{id}/tasks", item).retrieve().body(JsonNode.class)).isNotEmpty();
            var pull = http.get().uri("/work-items/{id}/pull-request", item).retrieve().body(JsonNode.class);
            github.merge("acme/pr", pull.path("number").asInt());
            await().atMost(Duration.ofSeconds(60)).until(
                    () -> shop.item(item).path("status").asString().equals("DONE"));

            // The release, which two people sign.
            http.post().uri(PROJECT + "/releases")
                    .body(Map.of("version", "1.0", "from", Map.of("pr", start)))
                    .retrieve()
                    .toBodilessEntity();
            var read = await().atMost(Duration.ofSeconds(60))
                    .until(this::release, found -> !found.path("reading").asBoolean());
            var covers = read.path("openPoints").valueStream().map(point -> point.path("key").asString()).toList();
            var revision = read.path("revision").asInt();
            if (!covers.isEmpty()) {
                revision = act("statements", Map.of(
                                "revision", revision, "text", "Tried by hand", "covers", covers))
                        .path("revision")
                        .asInt();
            }
            var release = act("submit", Map.of("revision", revision));
            var released = release.path("signOff").path("digest").asString();
            for (var role : List.of("release-manager", "qa-lead")) {
                var token = factory.approverToken(role);
                shop.as(token)
                        .post()
                        .uri(PROJECT + "/releases/1/approve")
                        .body(Map.of(
                                "role", role, "digest", released,
                                "signature", sign(token, "release:audited/1", released)))
                        .retrieve()
                        .toBodilessEntity();
            }
            await().atMost(Duration.ofSeconds(60)).until(
                    () -> release().path("status").asString().equals("RELEASED"));
            assertThat(github.tags("acme/pr")).containsExactly("v1.0");

            var pack = http.get().uri(PROJECT + "/releases/1/audit-pack").retrieve().body(byte[].class);
            var files = new ArrayList<String>();
            try (var zip = new ZipInputStream(new ByteArrayInputStream(pack))) {
                for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                    files.add(entry.getName());
                }
            }
            assertThat(files).contains(
                    "manifest.json", "traceability.csv", "work-items/" + item + ".json", "scope.json",
                    "sign-off.json");

            github.deployment("acme/pr", github.taggedCommit("acme/pr", "v1.0"), "production", "success");
            await().atMost(Duration.ofSeconds(60)).until(() -> !release().path("deployments").isEmpty());
            shop.awaitRequirement(requirement, "DEPLOYED");
        }
    }

    private static Map<String, Object> project() {
        var people = List.of(
                "e2e-requester", "e2e-code-owner", "e2e-security", "e2e-product-owner", "e2e-release-manager",
                "e2e-qa-lead");
        var project = Planned.project("audited", "regulated@1.0.0");
        project.put("members", people);
        project.put("approvers", Map.of(
                "code-owner", List.of("e2e-code-owner"),
                "security", List.of("e2e-security"),
                "product-owner", List.of("e2e-product-owner"),
                "release-manager", List.of("e2e-release-manager"),
                "qa-lead", List.of("e2e-qa-lead")));
        project.put("iterations", Map.of(
                "mode", "timeboxed",
                "weeks", 2,
                "reviewHours", 30,
                "agentBudgetUsd", 400,
                "reviewMinutesPerWorkItem", 180,
                "costPerWorkItemUsd", 30));
        return project;
    }

    private JsonNode release() {
        return http.get().uri(PROJECT + "/releases/1").retrieve().body(JsonNode.class);
    }

    private JsonNode act(String action, Map<String, Object> body) {
        return http.post().uri(PROJECT + "/releases/1/" + action).body(body).retrieve().body(JsonNode.class);
    }

    /** Decides one missing role of an open gate with a signature, as the person who has that role. */
    private void approveSigned(JsonNode gate) {
        var role = gate.path("missingRoles").get(0).asString();
        // The requester of the work of an iteration decides about its specification.
        var token = role.equals("requester") ? factory.requesterToken() : factory.approverToken(role);
        var change = gate.path("change").asString();
        factory.client(Service.CONTROL_PLANE)
                .defaultHeaders(headers -> headers.setBearerAuth(token))
                .build()
                .post()
                .uri("/gates/{id}/approve", gate.path("id").asString())
                .body(Map.of(
                        "role", role, "change", change,
                        "signature", sign(token, "gate:" + gate.path("id").asString(), change)))
                .retrieve()
                .toBodilessEntity();
    }

    /** Signs in to the portal as the holder of the token and confirms one decision with the password. */
    private String sign(String token, String subject, String digest) {
        var login = factory.loginOf(token);
        var portal = factory.client(Service.CONTROL_PLANE).build();
        var session = portal.post()
                .uri("/session")
                .header("X-Asf-Portal", "1")
                .body(Map.of("name", login.name(), "password", login.password()))
                .retrieve()
                .toBodilessEntity()
                .getHeaders()
                .getFirst("Set-Cookie")
                .split(";")[0];
        return portal.post()
                .uri("/signatures")
                .header("Cookie", session)
                .header("X-Asf-Portal", "1")
                .body(Map.of("password", login.password(), "subject", subject, "digest", digest))
                .retrieve()
                .body(JsonNode.class)
                .path("signature")
                .asString();
    }
}
