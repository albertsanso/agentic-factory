package dev.asf.llmgateway.runtime;

import com.anthropic.backends.AnthropicBackend;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import dev.asf.agentexecution.api.UsageLedger;
import dev.asf.agentexecution.client.HttpUsageLedger;
import dev.asf.governance.api.BudgetGuard;
import dev.asf.governance.client.HttpBudgetGuard;
import dev.asf.llmgateway.adapter.anthropic.AnthropicModelProvider;
import dev.asf.llmgateway.core.RunAllowance;
import dev.asf.llmgateway.core.UsageRecorder;
import dev.asf.llmgateway.core.application.completeconversation.CompleteConversationCommandHandler;
import dev.asf.llmgateway.core.domain.model.ModelRoute;
import dev.asf.llmgateway.core.domain.model.PriceList;
import dev.asf.platform.observability.Answers;
import dev.asf.platform.observability.Spans;
import dev.asf.platform.security.BearerTokenInterceptor;
import dev.asf.platform.security.ServiceName;
import dev.asf.platform.security.TokenIssuer;
import io.micrometer.observation.ObservationRegistry;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.SynchronousCommandBus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.annotation.Bean;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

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
    HealthIndicator credentialsHealthIndicator() {
        return new Credentials(AnthropicBackend.fromEnv());
    }

    @Bean
    HealthIndicator controlPlaneHealthIndicator(@Value("${asf.control-plane-url}") URI url) {
        return new Answers(url);
    }

    /** Without a price for the model it asks for, no cost would be known at all. */
    @Bean
    PriceList priceList(
            @Value("${asf.llm.prices-file}") String pricesFile, @Value("${asf.llm.model}") String model)
            throws IOException {
        // Not injected as a Path: Spring would read a relative one as a resource of the web application.
        var file = Path.of(pricesFile);
        var prices = ModelPriceFiles.read(file);
        if (!prices.has(model)) {
            throw new IllegalStateException(
                    "No price for model '%s' in %s".formatted(model, file.toAbsolutePath()));
        }
        return prices;
    }

    @Bean
    TokenIssuer tokenIssuer(@Value("${asf.service-key-file}") String keyFile) {
        // Not injected as a Path: Spring would read a relative one as a resource of the web application.
        return TokenIssuer.read(ServiceName.LLM_GATEWAY, Path.of(keyFile), Clock.systemUTC());
    }

    @Bean
    UsageLedger usageLedger(
            @Value("${asf.control-plane-url}") URI url, TokenIssuer identity, ObservationRegistry observations) {
        return new HttpUsageLedger(controlPlane(url, Duration.ofSeconds(30), identity, observations));
    }

    /** Spring closes it after the last request is answered. */
    @Bean(destroyMethod = "close")
    UsageRecorder usageRecorder(UsageLedger ledger, PriceList prices) {
        return new UsageRecorder(ledger, prices, Clock.systemUTC());
    }

    /** A call waits for the answer, so an unreachable control plane must not hold it up for long. */
    @Bean
    BudgetGuard budgetGuard(
            @Value("${asf.control-plane-url}") URI url, TokenIssuer identity, ObservationRegistry observations) {
        return new HttpBudgetGuard(controlPlane(url, Duration.ofSeconds(5), identity, observations));
    }

    @Bean
    CommandBus commandBus(
            AnthropicClient client,
            UsageRecorder usage,
            BudgetGuard budgets,
            PriceList prices,
            Spans spans,
            @Value("${asf.llm.model}") String model,
            @Value("${asf.llm.effort}") String effort,
            @Value("${asf.llm.max-output-tokens}") int maxOutputTokens) {
        return new SynchronousCommandBus(List.of(new CompleteConversationCommandHandler(
                new TracedModelProvider(new AnthropicModelProvider(client), prices, spans), new ModelRoute(model, effort, maxOutputTokens),
                usage,
                new RunAllowance(budgets, usage))));
    }

    private static RestClient controlPlane(
            URI url, Duration readTimeout, TokenIssuer identity, ObservationRegistry observations) {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(readTimeout);
        return RestClient.builder()
                .baseUrl(url)
                .requestFactory(factory)
                // Also sends the trace context.
                .observationRegistry(observations)
                .requestInterceptor(new BearerTokenInterceptor(identity, ServiceName.CONTROL_PLANE, Clock.systemUTC()))
                .build();
    }
}
