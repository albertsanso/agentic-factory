package dev.asf.toolgateway.core;

import dev.asf.agentexecution.api.RunGrant;
import dev.asf.platform.kernel.RunId;
import dev.asf.toolgateway.core.domain.model.ToolDefinition;
import dev.asf.toolgateway.core.domain.model.ToolPolicy;
import dev.asf.toolgateway.core.domain.model.ToolResult;
import dev.asf.toolgateway.core.domain.port.Tool;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToolGatewayTest {

    private final AtomicInteger calls = new AtomicInteger();
    private final Tool tool = new Tool() {
        @Override
        public ToolDefinition definition() {
            return new ToolDefinition("write_file", "", Map.of());
        }

        @Override
        public ToolResult call(RunGrant grant, Map<String, Object> arguments) {
            calls.incrementAndGet();
            return ToolResult.ok("written");
        }
    };

    @Test
    void callsAToolThatTheRoleMayUse() {
        var gateway = new ToolGateway(List.of(tool), new ToolPolicy(Map.of("coder", Set.of("write_file"))));

        assertEquals(ToolResult.ok("written"), gateway.call(grant("coder"), "write_file", Map.of()));
    }

    @Test
    void neverCallsAToolThatTheRoleMayNotUse() {
        var gateway = new ToolGateway(List.of(tool), new ToolPolicy(Map.of("coder", Set.of("write_file"))));

        assertTrue(gateway.call(grant("reviewer"), "write_file", Map.of()).error());
        assertTrue(gateway.call(grant("coder"), "deploy", Map.of()).error());
        assertEquals(0, calls.get());
    }

    @Test
    void rejectsAPolicyWithAnUnknownTool() {
        var policy = new ToolPolicy(Map.of("coder", Set.of("wrte_file")));

        assertThrows(IllegalArgumentException.class, () -> new ToolGateway(List.of(tool), policy));
    }

    private static RunGrant grant(String role) {
        return new RunGrant(new RunId(UUID.randomUUID()), 1, role, "demo", null, false);
    }
}
