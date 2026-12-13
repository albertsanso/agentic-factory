package dev.asf.llmgateway.runtime;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import dev.asf.llmgateway.adapter.anthropic.AnthropicModelProvider;
import dev.asf.llmgateway.core.application.completeconversation.CompleteConversationCommandHandler;
import dev.asf.llmgateway.core.domain.model.ModelRoute;
import java.util.List;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.SynchronousCommandBus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication(scanBasePackages = "dev.asf.llmgateway")
public class LlmGatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(LlmGatewayApplication.class, args);
    }

    /** Reads the credentials from the environment or from an {@code ant auth login} profile. */
    @Bean(destroyMethod = "close")
    AnthropicClient anthropicClient() {
        return AnthropicOkHttpClient.fromEnv();
    }

    @Bean
    CommandBus commandBus(
            AnthropicClient client,
            @Value("${asf.llm.model}") String model,
            @Value("${asf.llm.effort}") String effort,
            @Value("${asf.llm.max-output-tokens}") int maxOutputTokens) {
        return new SynchronousCommandBus(List.of(new CompleteConversationCommandHandler(
                new AnthropicModelProvider(client), new ModelRoute(model, effort, maxOutputTokens))));
    }
}
