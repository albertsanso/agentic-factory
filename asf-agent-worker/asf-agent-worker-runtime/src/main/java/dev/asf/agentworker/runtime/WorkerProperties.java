package dev.asf.agentworker.runtime;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("asf.worker")
record WorkerProperties(
        URI controlPlaneUrl,
        URI llmGatewayUrl,
        URI toolGatewayUrl,
        int concurrency,
        Duration pollInterval,
        Duration shutdownLimit,
        Duration modelTimeout,
        Duration modelIdleTimeout,
        Duration toolTimeout,
        int maxModelCalls) {}
