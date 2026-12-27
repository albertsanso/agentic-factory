package dev.asf.execution.adapter.kubernetes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.execution.adapter.process.SandboxEgressContract;
import dev.asf.execution.core.SandboxFailure;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Sandboxes with an allow-list on the cluster of {@code scripts/cluster.sh}. */
class KubernetesSandboxEgressIT extends SandboxEgressContract {

    private final ContainerRuntime runtime = new KubernetesRuntime(TestCluster.settings(Duration.ofMinutes(10)));

    @Override
    protected ContainerRuntime runtime() {
        return runtime;
    }

    @Override
    protected String image() {
        return TestCluster.IMAGE;
    }

    /** The API of the cluster, which has a private address there. */
    @Override
    protected String anotherServer() {
        return "kubernetes.default.svc.cluster.local:443";
    }

    @Override
    protected void assertNothingLeftOf(SandboxKey id) throws Exception {
        assertEquals("", TestCluster.left(id.toString()));
    }

    @Test
    void removingTheProxyRemovesWhatBelongsToTheSandbox() throws Exception {
        var id = create(List.of("registry.test"));

        TestCluster.admin("delete", "pod", id + "-egress", "--namespace=" + TestCluster.NAMESPACE);

        for (var i = 0; i < 60 && !TestCluster.left(id.toString()).isEmpty(); i++) {
            Thread.sleep(500);
        }
        assertEquals("", TestCluster.left(id.toString()));
    }

    /** As on a cluster that accepts network rules and does not enforce them. */
    @Test
    void refusesASandboxWhenTheRulesAreNotInEffect() throws Exception {
        var manifests = Path.of("../../deploy/kubernetes").toAbsolutePath().normalize().toString();
        TestCluster.admin("delete", "networkpolicy", "--all", "--namespace=" + TestCluster.NAMESPACE);
        var tools = java.nio.file.Files.createTempDirectory("asf-kubectl-");
        var tool = tools.resolve("kubectl");
        // Accepts the rules of the sandbox and does not create them.
        java.nio.file.Files.writeString(tool, """
                #!/bin/sh
                case "$*" in *' create '*)
                    input=$(cat)
                    case "$input" in *'"NetworkPolicy"'*) echo '{}'; exit 0 ;; esac
                    printf '%s' "$input" | exec kubectl "$@"
                    exit ;;
                esac
                exec kubectl "$@"
                """);
        assertTrue(tool.toFile().setExecutable(true));
        try {
            var runtime = new KubernetesRuntime(TestCluster.settings(
                    tool.toString(), "asf-sandbox", "256m", Duration.ofMinutes(2), Duration.ofMinutes(2)));
            var name = "asf-test-open-" + java.util.UUID.randomUUID().toString().substring(0, 8);

            var failure = assertThrows(
                    SandboxFailure.class,
                    () -> runtime.start(name, image(), "abc", List.of("registry.test")));

            assertTrue(failure.getMessage().contains("second port of the proxy"), failure.getMessage());
            assertEquals("", TestCluster.left(name));
        } finally {
            TestCluster.admin("apply", "-k", manifests);
            java.nio.file.Files.delete(tool);
            java.nio.file.Files.delete(tools);
        }
    }
}
