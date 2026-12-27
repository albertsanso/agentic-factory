package dev.asf.execution.adapter.kubernetes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.asf.execution.adapter.process.PreviewContract;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import java.time.Duration;
import java.util.List;

/** Applications in sandboxes on the cluster of {@code scripts/cluster.sh}. */
class KubernetesPreviewIT extends PreviewContract {

    private final ContainerRuntime runtime = new KubernetesRuntime(TestCluster.settings(Duration.ofMinutes(10)));

    @Override
    protected ContainerRuntime runtime() {
        return runtime;
    }

    @Override
    protected String image() {
        return TestCluster.IMAGE;
    }

    @Override
    protected String doorImage() {
        return TestCluster.PROXY_IMAGE;
    }

    @Override
    protected void killDoor(SandboxKey id) throws Exception {
        TestCluster.admin("exec", id.toString(), "--namespace=" + TestCluster.NAMESPACE, "--container=door", "--", "sh",
                "-c", "for p in /proc/[0-9]*; do grep -qa 'app[.]jar.door' $p/cmdline && kill ${p#/proc/}; done; true");
    }

    @Override
    protected List<String> unreachable(SandboxKey id, SandboxKey other) throws Exception {
        var neighbour = TestCluster.admin(
                "get", "pod", other.toString(), "--namespace=" + TestCluster.NAMESPACE,
                "--output=jsonpath={.status.podIP}").strip();
        var node = TestCluster.admin(
                "get", "pod", id.toString(), "--namespace=" + TestCluster.NAMESPACE,
                "--output=jsonpath={.status.hostIP}").strip();
        var addresses = new java.util.ArrayList<>(
                List.of("1.1.1.1:443", "169.254.169.254:80", node + ":10250", "kubernetes.default.svc:443"));
        // A sandbox without a list of hosts has no address at all.
        if (!neighbour.isEmpty()) {
            addresses.add(neighbour + ":" + PORT);
        }
        return addresses;
    }

    /** A pod publishes a port only if its manifest says so, or if a service points at it. */
    @Override
    protected void assertNothingPublished(SandboxKey id) throws Exception {
        assertEquals("", TestCluster.admin(
                "get", "services", "--namespace=" + TestCluster.NAMESPACE, "--output=name")
                .replaceAll("(?m)^No resources found.*\\n?", "").strip());
    }

    @Override
    protected void assertNothingLeftOf(SandboxKey id) throws Exception {
        assertEquals("", TestCluster.left(id.toString()));
    }
}
