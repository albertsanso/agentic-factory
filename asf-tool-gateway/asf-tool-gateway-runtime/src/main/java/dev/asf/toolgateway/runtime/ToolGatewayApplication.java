package dev.asf.toolgateway.runtime;

import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.client.HttpRunAccess;
import dev.asf.execution.client.HttpSandboxClient;
import dev.asf.toolgateway.adapter.sandbox.SandboxTools;
import dev.asf.toolgateway.adapter.sandbox.Workspace;
import dev.asf.toolgateway.core.ToolGateway;
import dev.asf.toolgateway.mcp.McpEndpoint;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServlet;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.file.Path;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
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
    RunAccess runAccess(@Value("${asf.control-plane-url}") URI url) {
        return new HttpRunAccess(http(url, Duration.ofSeconds(30)));
    }

    @Bean
    ToolGateway toolGateway(
            RunAccess runs, @Value("${asf.execution-url}") URI url, @Value("${asf.agents-dir}") Path agentsDir)
            throws IOException {
        // Longer than the slowest command and the first download of a sandbox image.
        var sandboxes = new HttpSandboxClient(http(url, Duration.ofMinutes(25)));
        return new ToolGateway(
                new SandboxTools(new Workspace(runs, sandboxes)).all(), ToolPolicyFiles.read(agentsDir));
    }

    @Bean
    ServletRegistrationBean<HttpServlet> mcpServlet(ToolGateway gateway) {
        return new ServletRegistrationBean<>(McpEndpoint.servlet(gateway), McpEndpoint.PATH);
    }

    @Bean
    FilterRegistrationBean<Filter> mcpAuthentication(RunAccess runs) {
        return new FilterRegistrationBean<>(McpEndpoint.authentication(runs));
    }

    private static RestClient http(URI baseUrl, Duration readTimeout) {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(readTimeout);
        return RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }
}
