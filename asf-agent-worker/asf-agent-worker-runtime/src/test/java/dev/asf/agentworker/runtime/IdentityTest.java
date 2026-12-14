package dev.asf.agentworker.runtime;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;

class IdentityTest {

    @TempDir
    Path directory;

    @Test
    void doesNotStartWithoutItsKey() {
        var key = directory.resolve("missing.key");

        assertThatThrownBy(() -> new SpringApplicationBuilder(AgentWorkerApplication.class)
                .run(
                        "--asf.service-key-file=" + key,
                        "--asf.worker.agents-dir=../../config/agents"))
                .hasStackTraceContaining("The key file " + key + " is missing");
    }
}
