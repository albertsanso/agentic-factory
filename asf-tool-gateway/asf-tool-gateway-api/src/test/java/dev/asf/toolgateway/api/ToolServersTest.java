package dev.asf.toolgateway.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ToolServersTest {

    @Test
    void readsAServer() {
        var servers = parse(Map.of(
                "url", "https://docs.example.com/mcp",
                "credential", "bearer",
                "repositories", List.of("shop"),
                "tools", List.of("search", "get_page")));

        var server = servers.server("docs").orElseThrow();
        assertEquals(Duration.ofSeconds(60), server.timeout());
        assertEquals(Set.of("docs__get_page", "docs__search"), servers.toolNames());
        assertTrue(server.allows("shop"));
        assertTrue(!server.allows("billing") && !server.allows(null));
        assertTrue(servers.serverOf("docs__search").isPresent());
        assertTrue(servers.serverOf("docs__delete").isEmpty());
        assertNull(parse(valid("repositories", "all")).server("docs").orElseThrow().repositories());
    }

    @Test
    void readsNoServers() {
        assertTrue(ToolServers.parse(null).byName().isEmpty());
        assertTrue(ToolServers.parse(Map.of("asf", Map.of("tool-servers", Map.of()))).byName().isEmpty());
    }

    @Test
    void refusesWhatIsWrongAndNamesTheServer() {
        for (var settings : List.of(
                valid("color", "red"),
                valid("repositories", null),
                valid("repositories", List.of()),
                valid("tools", List.of()),
                valid("tools", List.of("a.b")),
                valid("credential", "basic"),
                valid("url", "ftp://docs.example.com"),
                valid("url", "http://docs.example.com/mcp"),
                valid("timeout-seconds", 0),
                valid("timeout-seconds", 301))) {
            var refused = assertThrows(IllegalArgumentException.class, () -> parse(settings), settings.toString());
            assertTrue(refused.getMessage().contains("docs"), refused.getMessage());
        }
        assertThrows(IllegalArgumentException.class, () -> ToolServers.parse(
                Map.of("asf", Map.of("tool-servers", Map.of("My_Docs", valid("tools", List.of("search")))))));
        assertThrows(IllegalArgumentException.class, () -> ToolServers.parse(Map.of("asf", Map.of("tools", Map.of()))));
    }

    @Test
    void allowsHttpWithoutACredentialAndOnTheSameMachine() {
        for (var url : List.of("http://localhost:1/mcp", "http://127.0.0.1/mcp", "http://[::1]:8/mcp")) {
            parse(valid("url", url));
        }
        parse(valid("url", "http://docs.internal/mcp", "credential", "none"));
    }

    private static Map<String, Object> valid(Object... changes) {
        var settings = new HashMap<String, Object>(Map.of(
                "url", "https://docs.example.com/mcp",
                "credential", "header:X-Api-Key",
                "repositories", List.of("shop"),
                "tools", List.of("search")));
        for (int i = 0; i < changes.length; i += 2) {
            if (changes[i + 1] == null) {
                settings.remove(changes[i]);
            } else {
                settings.put((String) changes[i], changes[i + 1]);
            }
        }
        return settings;
    }

    private static ToolServers parse(Map<String, Object> settings) {
        return ToolServers.parse(Map.of("asf", Map.of("tool-servers", Map.of("docs", settings))));
    }
}
