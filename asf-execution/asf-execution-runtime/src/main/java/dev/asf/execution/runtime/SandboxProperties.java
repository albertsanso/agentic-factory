package dev.asf.execution.runtime;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("asf.sandbox")
record SandboxProperties(
        @DefaultValue("container-tool") Platform platform,
        @DefaultValue Kubernetes kubernetes,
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
        @DefaultValue("24h") Duration maxPreviewLifetime,
        @DefaultValue List<String> scannerEgress,
        @DefaultValue Map<String, RepositoryProperties> repositories) {

    /** Whether sandboxes have a kernel of their own ({@code runtime} provides it) or share that of the host. */
    enum Isolation {
        OWN_KERNEL,
        SHARED_KERNEL
    }

    /** Where sandboxes run: as containers of the tool on this machine, or as pods of a cluster. */
    enum Platform {
        CONTAINER_TOOL,
        KUBERNETES
    }

    /** {@code kubeconfig} is a file of its own for this process; the usual one of kubectl is never used. */
    record Kubernetes(
            @DefaultValue("kubectl") String kubectl,
            String kubeconfig,
            @DefaultValue("asf-sandboxes") String namespace,
            @DefaultValue("asf-sandbox") String runtimeClass,
            @DefaultValue("asf-sandbox-egress") String runtimeClassEgress,
            @DefaultValue("500m") String cpuRequest,
            @DefaultValue("4m") Duration startTimeout) {}

    record RepositoryProperties(String url, String image, @DefaultValue List<String> egress) {}

    /** A repository with an allow-list needs the image of the proxy that enforces it. */
    SandboxProperties {
        if (platform == Platform.KUBERNETES) {
            if (kubernetes.kubeconfig() == null || kubernetes.kubeconfig().isBlank()) {
                throw new IllegalStateException(
                        "asf.sandbox.platform is kubernetes, but asf.sandbox.kubernetes.kubeconfig is not set");
            }
            if (isolation == Isolation.SHARED_KERNEL) {
                throw new IllegalStateException("asf.sandbox.isolation is shared-kernel, which asf.sandbox.platform "
                        + "kubernetes does not have: each sandbox on a cluster has a kernel of its own");
            }
        }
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
