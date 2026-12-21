package dev.asf.agentworker.runtime;

import dev.asf.agentexecution.client.HttpRunQueue;
import dev.asf.agentworker.adapter.mcp.McpToolbox;
import dev.asf.agentworker.core.Agent;
import dev.asf.agentworker.core.RunWorker;
import dev.asf.agentworker.core.application.workonce.WorkOnceCommandHandler;
import dev.asf.agentworker.core.domain.model.AgentLimits;
import dev.asf.llmgateway.client.HttpLlmClient;
import dev.asf.platform.observability.Answers;
import dev.asf.platform.observability.HealthEndpointsOnly;
import dev.asf.platform.observability.Spans;
import dev.asf.platform.security.BearerTokenInterceptor;
import dev.asf.platform.security.ServiceName;
import dev.asf.platform.security.TokenIssuer;
import io.micrometer.observation.ObservationRegistry;
import io.opentelemetry.api.OpenTelemetry;
import jakarta.servlet.Filter;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;
import org.albertsanso.commons.command.SynchronousCommandBus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@SpringBootApplication
@EnableConfigurationProperties(WorkerProperties.class)
public class AgentWorkerApplication {

    public static void main(String[] args) {
        SpringApplication.run(AgentWorkerApplication.class, args);
    }

    /** The worker has no API: its server answers liveness and readiness only. */
    @Bean
    FilterRegistrationBean<Filter> healthEndpointsOnly() {
        return HealthEndpointsOnly.filter();
    }

    @Bean
    HealthIndicator controlPlaneHealthIndicator(WorkerProperties properties) {
        return new Answers(properties.controlPlaneUrl());
    }

    @Bean
    TokenIssuer tokenIssuer(@Value("${asf.service-key-file}") String keyFile) {
        return TokenIssuer.read(ServiceName.AGENT_WORKER, Path.of(keyFile), Clock.systemUTC());
    }

    @Bean
    WorkerPool workerPool(
            WorkerProperties properties,
            @Value("${spring.lifecycle.timeout-per-shutdown-phase}") Duration shutdownPhase,
            TokenIssuer identity,
            Spans spans,
            OpenTelemetry telemetry,
            ObservationRegistry observations) {
        if (shutdownPhase.compareTo(properties.shutdownLimit()) <= 0) {
            throw new IllegalStateException("spring.lifecycle.timeout-per-shutdown-phase (" + shutdownPhase
                    + ") must be longer than asf.worker.shutdown-limit (" + properties.shutdownLimit()
                    + "), or the shutdown cuts the runs short");
        }
        var executor = Executors.newVirtualThreadPerTaskExecutor();
        var runs = new HttpRunQueue(
                http(properties.controlPlaneUrl(), Duration.ofMinutes(5), identity, ServiceName.CONTROL_PLANE, observations));
        var llm = new TracedLlmApi(
                new HttpLlmClient(http(
                        properties.llmGatewayUrl(),
                        properties.modelTimeout(),
                        identity,
                        ServiceName.LLM_GATEWAY,
                        observations),
                        properties.modelIdleTimeout()),
                spans);
        var agent = new Agent(
                llm,
                new TracedToolbox(
                        new McpToolbox(
                                properties.toolGatewayUrl(), properties.toolTimeout(), telemetry.getPropagators()),
                        spans),
                new AgentLimits(properties.maxModelCalls(), 5, Duration.ofSeconds(2)));
        return new WorkerPool(
                new SynchronousCommandBus(List.of(new WorkOnceCommandHandler(new RunWorker(runs, agent, executor)))),
                executor, properties.concurrency(), properties.pollInterval(), properties.shutdownLimit());
    }

    private static RestClient http(
            URI baseUrl,
            Duration readTimeout,
            TokenIssuer identity,
            ServiceName receiver,
            ObservationRegistry observations) {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(readTimeout);
        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                // Also sends the trace context.
                .observationRegistry(observations)
                .requestInterceptor(new BearerTokenInterceptor(identity, receiver, Clock.systemUTC()))
                .build();
    }
}
