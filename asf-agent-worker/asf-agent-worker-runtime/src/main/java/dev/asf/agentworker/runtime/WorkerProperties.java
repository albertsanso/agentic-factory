package dev.asf.agentworker.runtime;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("asf.worker")
record WorkerProperties(
        URI controlPlaneUrl,
        URI llmGatewayUrl,
        URI toolGatewayUrl,
        Path agentsDir,
        int concurrency,
        Duration pollInterval,
        Duration modelTimeout,
        Duration toolTimeout,
        int maxModelCalls) {}
