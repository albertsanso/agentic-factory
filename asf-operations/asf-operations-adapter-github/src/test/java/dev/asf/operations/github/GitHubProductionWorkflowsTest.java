package dev.asf.operations.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import dev.asf.operations.core.WorkflowOutcomeUnknown;
import dev.asf.operations.core.WorkflowRefused;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class GitHubProductionWorkflowsTest {

    private final HttpServer server;
    private final List<String> dispatched = new ArrayList<>();
    private int status = 204;

    GitHubProductionWorkflowsTest() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            var path = exchange.getRequestURI().getPath();
            var request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            var code = 200;
            var body = "{\"id\": 1}";
            if (path.endsWith("/access_tokens")) {
                code = 201;
                body = "{\"token\": \"t\"}";
            } else if (path.endsWith("/dispatches")) {
                dispatched.add(path + " " + request);
                code = status;
                body = "";
            }
            var bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(code, bytes.length == 0 ? -1 : bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private GitHubProductionWorkflows workflows() throws NoSuchAlgorithmException {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        var key = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder().encodeToString(generator.generateKeyPair().getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n";
        return GitHubProductionWorkflows.create(
                "http://127.0.0.1:" + server.getAddress().getPort(), "1", key, Clock.systemUTC());
    }

    @Test
    void startsTheWorkflowWithItsInputs() throws Exception {
        workflows().prepare("acme/shop").send("deploy.yml", "main", Map.of("commit", "abc"));

        assertEquals(1, dispatched.size());
        assertTrue(dispatched.getFirst().startsWith("/repos/acme/shop/actions/workflows/deploy.yml/dispatches "));
        assertTrue(dispatched.getFirst().contains("\"commit\":\"abc\""));
    }

    @Test
    void aRefusalStartedNothingAndAnythingElseIsUnknown() throws Exception {
        var start = workflows().prepare("acme/shop");

        status = 422;
        assertThrows(WorkflowRefused.class, () -> start.send("deploy.yml", "main", Map.of()));
        status = 500;
        assertThrows(WorkflowOutcomeUnknown.class, () -> start.send("deploy.yml", "main", Map.of()));
    }
}
