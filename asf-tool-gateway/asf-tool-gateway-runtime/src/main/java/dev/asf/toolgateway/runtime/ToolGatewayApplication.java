package dev.asf.toolgateway.runtime;

import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.client.HttpRunAccess;
import dev.asf.execution.client.HttpSandboxClient;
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
import dev.asf.toolgateway.mcp.McpEndpoint;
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
    RunAccess runAccess(@Value("${asf.control-plane-url}") URI url, TokenIssuer identity) {
        return new HttpRunAccess(http(url, Duration.ofSeconds(30), identity, ServiceName.CONTROL_PLANE));
    }

    @Bean
    ToolGateway toolGateway(
            RunAccess runs,
            TokenIssuer identity,
            @Value("${asf.execution-url}") URI url,
            @Value("${asf.agents-dir}") Path agentsDir)
            throws IOException {
        // Longer than the slowest command and the first download of a sandbox image.
        var sandboxes = new HttpSandboxClient(
                http(url, Duration.ofMinutes(25), identity, ServiceName.EXECUTION));
        return new ToolGateway(
                new SandboxTools(new Workspace(runs, sandboxes)).all(), ToolPolicyFiles.read(agentsDir));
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
    ApplicationRunner warnIfExposed(ServerProperties server) {
        return _ -> Exposure.check(server.getAddress(), Ssl.isEnabled(server.getSsl()));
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
