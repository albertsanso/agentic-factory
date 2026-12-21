package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.asf.e2e.Factory.Service;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * A repository that lists a host: its sandboxes reach that host through their proxy and no other, and each request is
 * stored with the tool call that made it. The proxy never connects to a private address, so the listed host is a
 * public one and the test is skipped without internet access.
 */
class EgressIT {

    private static final String PROXY_IMAGE = "localhost/asf-test/egress-proxy:e2e";

    @TempDir
    Path directory;

    @Test
    void aRunReachesTheHostOfItsRepositoryAndTheRefusedRequestIsStoredToo() throws Exception {
        assumeTrue(internet(), "no internet access");
        buildProxyImage(Factory.containerCli());
        try (var claude = new FakeClaude();
                var factory = new Factory(
                        claude.url(),
                        directory,
                        Factory::writeReadme,
                        "test-key",
                        Map.of(Service.EXECUTION, Map.of(
                                "ASF_SANDBOX_REPOSITORIES_DEMO_EGRESS_0", "example.com",
                                "ASF_SANDBOX_EGRESS_PROXY_IMAGE", PROXY_IMAGE)))) {
            factory.start();
            var http = factory.api();
            var item = http.post()
                    .uri("/intents")
                    .body(Map.of("repository", "demo", "text", "Egress intent: fetch a page"))
                    .retrieve()
                    .body(JsonNode.class)
                    .path("id")
                    .asString();

            await().atMost(Duration.ofSeconds(120))
                    .until(
                            () -> {
                                var current = http.get().uri("/work-items/{id}", item).retrieve().body(JsonNode.class);
                                if (current.path("status").asString().equals("AWAITING_APPROVAL")) {
                                    factory.approve(item);
                                }
                                return current.path("status").asString();
                            },
                            status -> status.equals("DONE"));

            assertThat(requests(factory, item))
                    .containsExactly(
                            "example.com 443 ALLOWED LISTED run_command",
                            "example.org 443 REFUSED NOT_LISTED run_command");
            // The sandboxes and their proxies and networks are gone once the work is done.
            await().atMost(Duration.ofSeconds(30))
                    .until(() -> containers(factory, "ps", "--all", "--filter", "name=asf-", "--format", "{{.Names}}")
                            .isBlank());
        }
    }

    private static List<String> requests(Factory factory, String item) throws Exception {
        try (var connection = factory.database();
                var statement = connection.prepareStatement("""
                        select e.host || ' ' || e.port || ' ' || e.decision || ' ' || e.reason || ' ' || coalesce(t.tool, 'none')
                        from agent_execution.egress_request e
                        join agent_execution.run r on r.id = e.run_id
                        left join agent_execution.tool_call t on t.id = e.tool_call_id
                        where r.work_item_id = ?::uuid
                        order by e.sequence""")) {
            statement.setString(1, item);
            try (var rows = statement.executeQuery()) {
                var result = new ArrayList<String>();
                while (rows.next()) {
                    result.add(rows.getString(1));
                }
                return result;
            }
        }
    }

    private static String containers(Factory factory, String... arguments) throws Exception {
        var command = new ArrayList<>(List.of(factory.cli()));
        command.addAll(List.of(arguments));
        var process = new ProcessBuilder(command).start();
        var output = new String(process.getInputStream().readAllBytes());
        assertThat(process.waitFor()).isZero();
        return output;
    }

    private static boolean internet() throws Exception {
        return new ProcessBuilder("curl", "-sS", "-m", "10", "-o", "/dev/null", "https://example.com")
                        .start()
                        .waitFor()
                == 0;
    }

    /** From the jar of this build, on the image of the sandboxes, which has a Java runtime and is there already. */
    private static void buildProxyImage(String cli) throws Exception {
        Path jar;
        try (var files = Files.list(Path.of("../asf-execution/asf-execution-egress-proxy/target"))) {
            jar = files.filter(f -> f.getFileName().toString().matches("asf-execution-egress-proxy-.*\\.jar"))
                    .findFirst()
                    .orElseThrow();
        }
        var context = Files.createTempDirectory("asf-proxy-image-");
        Files.copy(jar, context.resolve("app.jar"));
        Files.writeString(
                context.resolve("Containerfile"),
                "FROM docker.io/library/maven:3-eclipse-temurin-25\nCOPY app.jar /app/app.jar\n");
        var process = new ProcessBuilder(cli, "build", "--file", "Containerfile", "--tag", PROXY_IMAGE, ".")
                .directory(context.toFile())
                .redirectErrorStream(true)
                .start();
        var output = new String(process.getInputStream().readAllBytes());
        assertThat(process.waitFor()).as(output).isZero();
    }
}
