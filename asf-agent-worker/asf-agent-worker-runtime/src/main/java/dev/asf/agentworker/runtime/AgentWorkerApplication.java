package dev.asf.agentworker.runtime;

import dev.asf.agentexecution.client.HttpRunQueue;
import dev.asf.agentworker.adapter.mcp.McpToolbox;
import dev.asf.agentworker.core.Agent;
import dev.asf.agentworker.core.RunWorker;
import dev.asf.agentworker.core.application.workonce.WorkOnceCommandHandler;
import dev.asf.agentworker.core.domain.model.AgentLimits;
import dev.asf.llmgateway.client.HttpLlmClient;
import dev.asf.platform.security.BearerTokenInterceptor;
import dev.asf.platform.security.ServiceName;
import dev.asf.platform.security.TokenIssuer;
import java.io.IOException;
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
import org.springframework.context.annotation.Bean;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@SpringBootApplication
@EnableConfigurationProperties(WorkerProperties.class)
public class AgentWorkerApplication {

    public static void main(String[] args) {
        SpringApplication.run(AgentWorkerApplication.class, args);
    }

    @Bean
    TokenIssuer tokenIssuer(@Value("${asf.service-key-file}") String keyFile) {
        return TokenIssuer.read(ServiceName.AGENT_WORKER, Path.of(keyFile), Clock.systemUTC());
    }

    @Bean
    WorkerPool workerPool(WorkerProperties properties, TokenIssuer identity) throws IOException {
        var executor = Executors.newVirtualThreadPerTaskExecutor();
        var runs = new HttpRunQueue(
                http(properties.controlPlaneUrl(), Duration.ofMinutes(5), identity, ServiceName.CONTROL_PLANE));
        var llm = new HttpLlmClient(
                http(properties.llmGatewayUrl(), properties.modelTimeout(), identity, ServiceName.LLM_GATEWAY));
        var agent = new Agent(
                llm,
                new PromptDirectory(properties.agentsDir()),
                new McpToolbox(properties.toolGatewayUrl(), properties.toolTimeout()),
                new AgentLimits(properties.maxModelCalls(), 5, Duration.ofSeconds(2)));
        return new WorkerPool(
                new SynchronousCommandBus(List.of(new WorkOnceCommandHandler(new RunWorker(runs, agent, executor)))),
                executor, properties.concurrency(), properties.pollInterval());
    }

    private static RestClient http(URI baseUrl, Duration readTimeout, TokenIssuer identity, ServiceName receiver) {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(readTimeout);
        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .requestInterceptor(new BearerTokenInterceptor(identity, receiver, Clock.systemUTC()))
                .build();
    }
}
