package dev.asf.controlplane;

import dev.asf.agentexecution.core.RunRepository;
import dev.asf.agentexecution.core.RunService;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.client.HttpSandboxClient;
import dev.asf.workmanagement.core.WorkItemRepository;
import dev.asf.workmanagement.core.WorkItemService;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Composition root of the bounded contexts hosted in this process. */
@Configuration
class ContextConfiguration {

    @Bean
    WorkItemService workItemService(WorkItemRepository repository, Clock clock) {
        return new WorkItemService(repository, clock);
    }

    @Bean
    SandboxApi sandboxApi(@Value("${asf.execution-url}") URI url) {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofMinutes(5));
        return new HttpSandboxClient(
                RestClient.builder().baseUrl(url).requestFactory(factory).build());
    }

    @Bean
    RunService runService(
            RunRepository repository,
            SandboxApi sandboxes,
            Clock clock,
            @Value("${asf.run-lease}") Duration lease,
            @Value("${asf.run-max-attempts}") int maxAttempts) {
        return new RunService(repository, sandboxes, clock, lease, maxAttempts);
    }
}
