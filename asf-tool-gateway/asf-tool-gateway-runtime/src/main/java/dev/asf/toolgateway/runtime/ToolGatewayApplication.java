package dev.asf.toolgateway.runtime;

import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.api.ToolCallLedger;
import dev.asf.agentexecution.client.HttpRunAccess;
import dev.asf.agentexecution.client.HttpToolCallLedger;
import dev.asf.execution.client.HttpSandboxClient;
import dev.asf.platform.observability.Answers;
import dev.asf.platform.observability.Spans;
import dev.asf.platform.security.BearerTokenInterceptor;
import dev.asf.platform.security.Exposure;
import dev.asf.platform.security.ServiceName;
import dev.asf.platform.security.TokenIssuer;
import dev.asf.toolgateway.adapter.sandbox.SandboxTools;
import dev.asf.toolgateway.adapter.sandbox.Workspace;
import dev.asf.toolgateway.core.ToolGateway;
import dev.asf.toolgateway.core.application.calltool.CallToolCommandHandler;
import dev.asf.toolgateway.core.application.listtools.ListToolsQueryHandler;
import dev.asf.toolgateway.core.application.mayusetool.MayUseToolQueryHandler;
import dev.asf.toolgateway.core.domain.port.Tool;
import dev.asf.toolgateway.mcp.McpEndpoint;
import io.micrometer.observation.ObservationRegistry;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServlet;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.SynchronousCommandBus;
import org.albertsanso.commons.query.QueryBus;
import org.albertsanso.commons.query.SynchronousQueryBus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.web.server.Ssl;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@SpringBootApplication
public class ToolGatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(ToolGatewayApplication.class, args);
    }

    @Bean
    TokenIssuer tokenIssuer(@Value("${asf.service-key-file}") String keyFile) {
        return TokenIssuer.read(ServiceName.TOOL_GATEWAY, Path.of(keyFile), Clock.systemUTC());
    }

    @Bean
    RunAccess runAccess(
            @Value("${asf.control-plane-url}") URI url, TokenIssuer identity, ObservationRegistry observations) {
        return new HttpRunAccess(
                http(url, Duration.ofSeconds(30), identity, ServiceName.CONTROL_PLANE, observations));
    }

    /** Every tool call waits for it twice, so it gives up sooner than other calls do. */
    @Bean
    ToolCallLedger toolCallLedger(
            @Value("${asf.control-plane-url}") URI url, TokenIssuer identity, ObservationRegistry observations) {
        return new HttpToolCallLedger(
                http(url, Duration.ofSeconds(10), identity, ServiceName.CONTROL_PLANE, observations));
    }

    @Bean
    ToolGateway toolGateway(
            RunAccess runs,
            ToolCallLedger ledger,
            TokenIssuer identity,
            @Value("${asf.execution-url}") URI url,
            @Value("${asf.agents-dir}") Path agentsDir,
            Spans spans,
            ObservationRegistry observations)
            throws IOException {
        // Longer than the slowest command and the first download of a sandbox image.
        var sandboxes = new HttpSandboxClient(
                http(url, Duration.ofMinutes(25), identity, ServiceName.EXECUTION, observations));
        return new ToolGateway(
                new SandboxTools(new Workspace(runs, sandboxes)).all().stream()
                        .<Tool>map(tool -> new TracedTool(tool, spans))
                        .toList(),
                ToolPolicyFiles.read(agentsDir),
                ledger);
    }

    @Bean
    CommandBus commandBus(ToolGateway gateway) {
        return new SynchronousCommandBus(List.of(new CallToolCommandHandler(gateway)));
    }

    @Bean
    QueryBus queryBus(ToolGateway gateway) {
        return new SynchronousQueryBus(
                List.of(new ListToolsQueryHandler(gateway), new MayUseToolQueryHandler(gateway)));
    }

    @Bean
    ServletRegistrationBean<HttpServlet> mcpServlet(CommandBus commands, QueryBus queries) {
        return new ServletRegistrationBean<>(McpEndpoint.servlet(commands, queries), McpEndpoint.PATH);
    }

    @Bean
    FilterRegistrationBean<Filter> mcpAuthentication(RunAccess runs) {
        return new FilterRegistrationBean<>(McpEndpoint.authentication(runs));
    }

    @Bean
    HealthIndicator controlPlaneHealthIndicator(@Value("${asf.control-plane-url}") URI url) {
        return new Answers(url);
    }

    @Bean
    HealthIndicator executionHealthIndicator(@Value("${asf.execution-url}") URI url) {
        return new Answers(url);
    }

    @Bean
    ApplicationRunner warnIfExposed(ServerProperties server) {
        return _ -> Exposure.check(server.getAddress(), Ssl.isEnabled(server.getSsl()));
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
