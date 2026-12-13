package dev.asf.agentworker.runtime;

import dev.asf.agentexecution.client.HttpRunQueue;
import dev.asf.agentworker.adapter.mcp.McpToolbox;
import dev.asf.agentworker.core.Agent;
import dev.asf.agentworker.core.RunWorker;
import dev.asf.agentworker.core.application.workonce.WorkOnceCommandHandler;
import dev.asf.agentworker.core.domain.model.AgentLimits;
import dev.asf.llmgateway.client.HttpLlmClient;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;
import org.albertsanso.commons.command.SynchronousCommandBus;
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
    WorkerPool workerPool(WorkerProperties properties) throws IOException {
        var executor = Executors.newVirtualThreadPerTaskExecutor();
        var runs = new HttpRunQueue(http(properties.controlPlaneUrl(), Duration.ofMinutes(5)));
        var llm = new HttpLlmClient(http(properties.llmGatewayUrl(), properties.modelTimeout()));
        var agent = new Agent(
                llm,
                new PromptDirectory(properties.agentsDir()),
                new McpToolbox(properties.toolGatewayUrl(), properties.toolTimeout()),
                new AgentLimits(properties.maxModelCalls(), 5, Duration.ofSeconds(2)));
        return new WorkerPool(
                new SynchronousCommandBus(List.of(new WorkOnceCommandHandler(new RunWorker(runs, agent, executor)))),
                executor, properties.concurrency(), properties.pollInterval());
    }

    private static RestClient http(URI baseUrl, Duration readTimeout) {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(readTimeout);
        return RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }
}
