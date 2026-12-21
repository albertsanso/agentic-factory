package dev.asf.llmgateway.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/** Starts the gateway with different sizes at which it summarises conversations. */
class CompactionConfigurationTest {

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

    private static int threshold(String... arguments) {
        try (var gateway = start(arguments)) {
            return gateway.getBean(CompactionThreshold.class).tokens();
        }
    }

    @Test
    void summarisesAt150000TokensByDefault() {
        assertThat(threshold()).isEqualTo(150_000);
    }

    @Test
    void startsTurnedOffAndAtTheSmallestSize() {
        assertThat(threshold("--asf.llm.compact-at-tokens=0")).isZero();
        assertThat(threshold("--asf.llm.compact-at-tokens=50000")).isEqualTo(50_000);
    }

    @Test
    void refusesToStartWithASizeThatIsNotPossibleAndNamesTheSetting() {
        for (var tokens : List.of("49999", "-1")) {
            assertThatThrownBy(() -> start("--asf.llm.compact-at-tokens=" + tokens))
                    .hasStackTraceContaining("asf.llm.compact-at-tokens");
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
