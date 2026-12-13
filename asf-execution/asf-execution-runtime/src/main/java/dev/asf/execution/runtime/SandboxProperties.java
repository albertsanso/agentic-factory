package dev.asf.execution.runtime;

import java.time.Duration;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("asf.sandbox")
record SandboxProperties(
        String containerCli,
        String defaultImage,
        String memory,
        String cpus,
        int processes,
        String workspaceSize,
        Duration lifetime,
        @DefaultValue Map<String, RepositoryProperties> repositories) {

    record RepositoryProperties(String url, String image) {}
}
