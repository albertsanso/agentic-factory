package dev.asf.llmgateway.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.llmgateway.core.domain.model.PriceList;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/** Starts the gateway with the price list of the repository. */
class ModelPricesTest {

    private static final Path PRICES = Path.of("../../config/model-prices.yaml");

    @TempDir
    static Path directory;

    private static Path identities;

    @BeforeAll
    static void credentials() {
        identities = Identities.in(directory);
        // Nothing is called; the client only wants to be given some.
        System.setProperty("anthropic.apiKey", "test");
    }

    @AfterAll
    static void forgetCredentials() {
        System.clearProperty("anthropic.apiKey");
    }

    @Test
    void startsWithAPriceForTheConfiguredModel() {
        try (var gateway = start(PRICES)) {
            assertThat(gateway.getBean(PriceList.class).has("claude-opus-5-5")).isTrue();
        }
    }

    @Test
    void refusesToStartWithoutAPriceForTheConfiguredModel() {
        assertThatThrownBy(() -> start(PRICES, "--asf.llm.model=claude-without-a-price"))
                .hasStackTraceContaining("No price for model 'claude-without-a-price'")
                .hasStackTraceContaining("model-prices.yaml");
    }

    @Test
    void refusesToStartWithoutAPriceList() {
        assertThatThrownBy(() -> start(Path.of("missing.yaml")))
                .hasStackTraceContaining("the price list is missing")
                .hasStackTraceContaining("missing.yaml");
    }

    private static ConfigurableApplicationContext start(Path prices, String... arguments) {
        var all = Stream.concat(
                        Stream.of(
                                "--server.port=0",
                                "--asf.llm.prices-file=" + prices,
                                "--asf.service-key-file=" + identities.resolve("keys/llm-gateway.key"),
                                "--asf.service-public-keys-dir=" + identities.resolve("public-keys")),
                        Stream.of(arguments))
                .toArray(String[]::new);
        return new SpringApplicationBuilder(LlmGatewayApplication.class).run(all);
    }
}
