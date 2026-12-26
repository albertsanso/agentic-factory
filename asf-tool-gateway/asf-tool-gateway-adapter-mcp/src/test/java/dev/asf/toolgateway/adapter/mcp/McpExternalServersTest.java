package dev.asf.toolgateway.adapter.mcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.toolgateway.core.ExternalServerException;
import dev.asf.toolgateway.core.domain.model.ExternalDefinition;
import dev.asf.toolgateway.core.domain.model.ToolResult;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class McpExternalServersTest {

    private static final String SECRET = "s3cr3t-token-0123456789";

    private FakeMcpServer server;
    private McpExternalServers client;

    @BeforeEach
    void start() throws IOException {
        server = new FakeMcpServer();
        client = client(Duration.ofSeconds(5));
    }

    @AfterEach
    void stop() {
        client.close();
        server.close();
    }

    private McpExternalServers client(Duration timeout) {
        var credential = new McpExternalServers.Credential("Authorization", "Bearer " + SECRET, SECRET);
        return new McpExternalServers(List.of(new McpExternalServers.Server("docs", server.url(), credential, timeout)));
    }

    @Test
    void listsAllPagesOfTools() throws Exception {
        server.pages.add(List.of(FakeMcpServer.tool("search", "Searches")));
        server.pages.add(List.of(FakeMcpServer.tool("get_page", "Reads")));

        var tools = client.list("docs");

        assertEquals(List.of("search", "get_page"), tools.stream().map(ExternalDefinition::name).toList());
        assertEquals(Boolean.TRUE, tools.getFirst().readOnlyHint());
        assertEquals("object", tools.getFirst().inputSchema().get("type"));
    }

    @Test
    void sendsTheNameTheArgumentsAndTheCredentialAndNothingAboutTheRun() {
        assertEquals(ToolResult.ok("found"), call());

        var sent = server.requests.stream().filter(request -> request.body().contains("tools/call")).findFirst()
                .orElseThrow();
        assertTrue(sent.body().contains("\"name\":\"search\""), sent.body());
        assertTrue(sent.body().contains("\"query\":\"handbook\""), sent.body());
        assertFalse(sent.body().contains("_meta"), sent.body());
        assertEquals(List.of("Bearer " + SECRET), header(sent, "Authorization"));
        assertTrue(header(sent, "traceparent").isEmpty());
        assertFalse(sent.headers().toString().toLowerCase().contains("baggage"));
    }

    @Test
    void answersWithTextStructuredContentAndNotesAboutTheRest() {
        server.result = """
                {"content": [{"type": "text", "text": "one"}, {"type": "text", "text": "two"},
                             {"type": "image", "data": "AAAA", "mimeType": "image/png"}]}""";
        assertEquals("one\ntwo\n[image of type image/png left out]", call().text());

        server.result = "{\"content\": [], \"structuredContent\": {\"b\": 2, \"a\": [true]}}";
        assertEquals("{\"a\":[true],\"b\":2}", call().text());

        server.result = "{\"content\": [{\"type\": \"text\", \"text\": \"no such page\"}], \"isError\": true}";
        assertEquals(ToolResult.error("no such page"), call());
    }

    @Test
    void cutsALongResultInTheMiddle() {
        server.result = "{\"content\": [{\"type\": \"text\", \"text\": \"" + "a".repeat(20_000) + "é".repeat(20_000)
                + "\"}]}";

        var text = call().text();

        assertTrue(text.startsWith("aaa"));
        assertTrue(text.endsWith("ééé"));
        assertTrue(text.contains("bytes left out"));
        assertTrue(text.getBytes(StandardCharsets.UTF_8).length < 30_100);
    }

    @Test
    void refusesAnAnswerAboveTheLimit() {
        server.result = "{\"content\": [{\"type\": \"text\", \"text\": \"" + "a".repeat(3 * 1024 * 1024) + "\"}]}";

        var result = call();

        assertTrue(result.error(), "the answer was taken");
        assertTrue(result.text().startsWith("The server 'docs' failed:"), result.text());
    }

    @Test
    void givesUpAfterTheTimeout() {
        client.close();
        client = client(Duration.ofSeconds(1));
        server.delayMillis = 3_000;

        var result = call();

        assertTrue(result.error());
        assertTrue(result.text().contains("'docs'"), result.text());
    }

    @Test
    void opensALostSessionAgain() {
        call();
        server.forgetSession();

        assertEquals(ToolResult.ok("found"), call());
    }

    @Test
    void followsNoRedirect() throws IOException {
        try (var other = new FakeMcpServer()) {
            server.redirectTo = other.url().toString();

            assertTrue(call().error());
            assertTrue(other.requests.isEmpty());
        }
    }

    @Test
    void replacesACredentialThatTheServerRepeats() throws Exception {
        server.pages.add(List.of(FakeMcpServer.tool("search", "Use " + SECRET)));
        assertEquals("Use [credential]", client.list("docs").getFirst().description());

        server.result = "{\"content\": [{\"type\": \"text\", \"text\": \"you sent " + SECRET + "\"}]}";
        assertEquals("you sent [credential]", call().text());

        server.status = 500;
        server.errorBody = "{\"error\": \"bad token " + SECRET + "\"}";
        var failed = call();
        assertTrue(failed.error());
        assertFalse(failed.text().contains(SECRET), failed.text());
    }

    @Test
    void saysThatAServerCannotBeReached() {
        server.close();

        var refused = assertThrows(ExternalServerException.class, () -> client.list("docs"));

        assertTrue(refused.getMessage().startsWith("The server 'docs' failed:"), refused.getMessage());
        assertTrue(call().error());
    }

    private ToolResult call() {
        return client.call("docs", "search", Map.of("query", "handbook"));
    }

    private static List<String> header(FakeMcpServer.Request request, String name) {
        return request.headers().entrySet().stream()
                .filter(entry -> entry.getKey().equalsIgnoreCase(name))
                .flatMap(entry -> entry.getValue().stream())
                .toList();
    }
}
