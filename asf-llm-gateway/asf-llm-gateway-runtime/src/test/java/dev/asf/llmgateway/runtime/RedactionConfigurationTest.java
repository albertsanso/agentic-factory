package dev.asf.llmgateway.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.llmgateway.core.Redactor;
import dev.asf.llmgateway.core.domain.model.Message;
import dev.asf.llmgateway.core.domain.model.ModelRequest;
import dev.asf.llmgateway.core.domain.model.ToolReply;
import dev.asf.platform.kernel.RunId;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/** Starts the gateway with different settings of what to redact. */
class RedactionConfigurationTest {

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

    private static String redacted(Redactor redactor) {
        var request = new ModelRequest(
                new RunId(new UUID(0, 1)),
                "system",
                List.of(new Message(null, null, List.of(new ToolReply("c", "mail jane@example.org", false)))),
                List.of(),
                Map.of());
        return redactor.redact(request).request().conversation().getFirst().toolOutputs().getFirst().text();
    }

    @Test
    void redactsNoPersonalDataByDefault() {
        try (var gateway = start()) {
            assertThat(redacted(gateway.getBean(Redactor.class))).isEqualTo("mail jane@example.org");
        }
    }

    @Test
    void redactsTheKindsThatAreSwitchedOn() {
        try (var gateway = start("--asf.llm.redact-personal-data=iban, email")) {
            assertThat(redacted(gateway.getBean(Redactor.class))).doesNotContain("jane@");
        }
    }

    @Test
    void refusesToStartWithAnUnknownKind() {
        assertThatThrownBy(() -> start("--asf.llm.redact-personal-data=email,passport"))
                .hasStackTraceContaining("passport");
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
