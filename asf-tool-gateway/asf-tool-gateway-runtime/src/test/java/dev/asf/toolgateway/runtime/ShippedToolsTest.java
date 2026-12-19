package dev.asf.toolgateway.runtime;

import static org.assertj.core.api.Assertions.assertThatCode;

import dev.asf.toolgateway.adapter.sandbox.SandboxTools;
import dev.asf.toolgateway.api.ToolCatalogue;
import dev.asf.toolgateway.core.ToolGateway;
import org.junit.jupiter.api.Test;

class ShippedToolsTest {

    @Test
    void theToolsOfTheSandboxAreThoseOfTheCatalogue() {
        // Defining the tools uses no sandbox.
        var tools = new SandboxTools(null).all();

        assertThatCode(() -> new ToolGateway(tools, ToolCatalogue.ARGUMENTS, null)).doesNotThrowAnyException();
    }
}
