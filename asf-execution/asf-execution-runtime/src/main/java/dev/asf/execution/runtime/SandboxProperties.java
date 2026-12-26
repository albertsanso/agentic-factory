package dev.asf.execution.runtime;

import java.time.Duration;
import java.util.List;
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
        @DefaultValue("own-kernel") Isolation isolation,
        @DefaultValue("runsc") String runtime,
        String egressProxyImage,
        String scannerImage,
        @DefaultValue List<String> scannerEgress,
        @DefaultValue Map<String, RepositoryProperties> repositories) {

    /** Whether sandboxes have a kernel of their own ({@code runtime} provides it) or share that of the host. */
    enum Isolation {
        OWN_KERNEL,
        SHARED_KERNEL
    }

    record RepositoryProperties(String url, String image, @DefaultValue List<String> egress) {}

    /** A repository with an allow-list needs the image of the proxy that enforces it. */
    SandboxProperties {
        if (isolation == Isolation.OWN_KERNEL && (runtime == null || runtime.isBlank())) {
            throw new IllegalStateException("asf.sandbox.runtime is empty, but sandboxes need their own kernel");
        }
        if (egressProxyImage == null || egressProxyImage.isBlank()) {
            var needing = repositories.entrySet().stream()
                    .filter(e -> !e.getValue().egress().isEmpty())
                    .map(Map.Entry::getKey)
                    .sorted()
                    .toList();
            if (!scannerEgress.isEmpty()) {
                throw new IllegalStateException(
                        "asf.sandbox.egress-proxy-image is not set, but asf.sandbox.scanner-egress lists hosts");
            }
            if (!needing.isEmpty()) {
                throw new IllegalStateException(
                        "asf.sandbox.egress-proxy-image is not set, but repositories %s have egress".formatted(needing));
            }
        }
    }
}
