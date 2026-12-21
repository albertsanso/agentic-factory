package dev.asf.llmgateway.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.llmgateway.rest.HeartbeatInterval;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/** Starts the gateway with different intervals of the heartbeats of long calls. */
class HeartbeatConfigurationTest {

    @TempDir
    static Path directory;

    private static Path identities;

    @BeforeAll
    static void credentials() {
        identities = Identities.in(directory);
        System.setProperty("anthropic.apiKey", "test");
    }

    @AfterAll
    static void forgetCredentials() {
        System.clearProperty("anthropic.apiKey");
    }

    private static Duration interval(String... arguments) {
        try (var gateway = start(arguments)) {
            return gateway.getBean(HeartbeatInterval.class).duration();
        }
    }

    @Test
    void sendsAHeartbeatEvery10SecondsByDefault() {
        assertThat(interval()).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void startsWithTheLongestInterval() {
        assertThat(interval("--asf.llm.heartbeat-interval=15s")).isEqualTo(Duration.ofSeconds(15));
    }

    @Test
    void refusesToStartWithAnIntervalThatIsNotPossibleAndNamesTheSetting() {
        for (var interval : List.of("0s", "-1s", "15001ms")) {
            assertThatThrownBy(() -> start("--asf.llm.heartbeat-interval=" + interval))
                    .hasStackTraceContaining("asf.llm.heartbeat-interval (ASF_LLM_HEARTBEAT_INTERVAL)");
        }
    }

    private static ConfigurableApplicationContext start(String... arguments) {
        var all = Stream.concat(
                        Stream.of(
                                "--server.port=0",
                                "--asf.llm.prices-file=" + Path.of("../../config/model-prices.yaml"),
                                "--asf.service-key-file=" + identities.resolve("keys/llm-gateway.key"),
                                "--asf.service-public-keys-dir=" + identities.resolve("public-keys")),
                        Stream.of(arguments))
                .toArray(String[]::new);
        return new SpringApplicationBuilder(LlmGatewayApplication.class).run(all);
    }
}
