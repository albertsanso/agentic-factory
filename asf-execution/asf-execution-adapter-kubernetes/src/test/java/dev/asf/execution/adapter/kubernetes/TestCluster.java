package dev.asf.execution.adapter.kubernetes;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** The cluster that {@code scripts/cluster.sh up} made. */
final class TestCluster {

    static final String IMAGE = "docker.io/library/maven:3-eclipse-temurin-25";
    static final String PROXY_IMAGE = "localhost/asf-test/egress-proxy:cluster";
    static final String NAMESPACE = "asf-sandboxes";
    private static final Path DIRECTORY = Path.of(System.getenv("ASF_CLUSTER_DIR") != null
            ? System.getenv("ASF_CLUSTER_DIR")
            : System.getProperty("user.home") + "/.cache/asf-cluster");

    private TestCluster() {}

    static ClusterSettings settings(Duration lifetime) {
        return settings("kubectl", "asf-sandbox", "256m", Duration.ofMinutes(2), lifetime);
    }

    static ClusterSettings settings(
            String kubectl, String runtimeClass, String memory, Duration startTimeout, Duration lifetime) {
        var kubeconfig = DIRECTORY.resolve("execution.kubeconfig");
        if (!Files.isRegularFile(kubeconfig)) {
            throw new IllegalStateException("There is no test cluster; run scripts/cluster.sh up");
        }
        return new ClusterSettings(
                kubectl, kubeconfig, NAMESPACE, runtimeClass, "asf-sandbox-egress", "100m", startTimeout, memory, "1",
                "64m", lifetime, PROXY_IMAGE);
    }

    /** A cluster in rootless containers applies no limits of pods. */
    static boolean limitsInEffect() {
        try {
            return Files.readString(DIRECTORY.resolve("limits")).strip().equals("full");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** kubectl with the rights of whoever made the cluster. */
    static String admin(String... arguments) throws Exception {
        var command = new ArrayList<>(List.of("kubectl", "--kubeconfig=" + DIRECTORY.resolve("admin.kubeconfig")));
        command.addAll(List.of(arguments));
        var process = new ProcessBuilder(command).redirectErrorStream(true).start();
        var output = new String(process.getInputStream().readAllBytes());
        if (process.waitFor() != 0) {
            throw new IOException(String.join(" ", command) + " failed: " + output);
        }
        return output;
    }

    static String left(String sandbox) throws Exception {
        return admin("get", "pods,networkpolicies", "--namespace=" + NAMESPACE,
                        "--selector=asf.dev/sandbox-name=" + sandbox, "--output=name")
                .replaceAll("(?m)^No resources found.*\\n?", "")
                .strip();
    }
}
