package dev.asf.agentworker.runtime;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("asf.worker")
record WorkerProperties(
        URI controlPlaneUrl,
        URI llmGatewayUrl,
        URI toolGatewayUrl,
        // Not a Path: with a web server, Spring reads a relative one as a resource of the web application.
        String agentsDir,
        int concurrency,
        Duration pollInterval,
        Duration modelTimeout,
        Duration toolTimeout,
        int maxModelCalls) {}
