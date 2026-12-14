package dev.asf.llmgateway.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.llmgateway.core.domain.model.PriceList;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/** Starts the gateway with the price list of the repository. */
class ModelPricesTest {

    private static final Path PRICES = Path.of("../../config/model-prices.yaml");

    @BeforeAll
    static void credentials() {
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
        var all = new String[arguments.length + 2];
        all[0] = "--server.port=0";
        all[1] = "--asf.llm.prices-file=" + prices;
        System.arraycopy(arguments, 0, all, 2, arguments.length);
        return new SpringApplicationBuilder(LlmGatewayApplication.class).run(all);
    }
}
