package dev.asf.llmgateway.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.llmgateway.core.domain.model.PriceList;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.yaml.snakeyaml.Yaml;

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

    /** Which model a run asks for is up to its agent version; the shipped ones must have a price. */
    @Test
    void hasAPriceForTheModelOfEveryShippedAgent() throws IOException {
        List<Path> definitions;
        try (var files = Files.walk(Path.of("../../config/agents"))) {
            definitions = files.filter(file -> file.endsWith("agent.yaml")).toList();
        }
        assertThat(definitions).isNotEmpty();
        try (var gateway = start(PRICES)) {
            var prices = gateway.getBean(PriceList.class);
            for (var definition : definitions) {
                Map<String, Object> settings = new Yaml().load(Files.readString(definition));
                assertThat(prices.has((String) settings.get("model"))).as(definition.toString()).isTrue();
            }
        }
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
