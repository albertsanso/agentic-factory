package dev.asf.execution.adapter.kubernetes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.execution.adapter.process.SandboxContract;
import dev.asf.execution.core.SandboxFailure;
import dev.asf.execution.core.SandboxFailure.Reason;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The contract of sandboxes, and what only a cluster has, on the cluster of {@code scripts/cluster.sh}. */
class KubernetesSandboxIT extends SandboxContract {

    @Override
    protected ContainerRuntime runtime(Duration lifetime) {
        return new KubernetesRuntime(TestCluster.settings(lifetime));
    }

    @Override
    protected String image() {
        return TestCluster.IMAGE;
    }

    @Override
    protected boolean isolatesKernels() {
        return true;
    }

    @Override
    protected String kernelOfTheMachine(SandboxKey id) throws Exception {
        var node = TestCluster.admin(
                "get", "pod", id.toString(), "--namespace=" + TestCluster.NAMESPACE, "-o", "jsonpath={.spec.nodeName}");
        return TestCluster.admin("get", "node", node.strip(), "-o", "jsonpath={.status.nodeInfo.kernelVersion}").strip();
    }

    @Override
    protected boolean limitsInEffect() {
        return TestCluster.limitsInEffect();
    }

    @Override
    protected Duration shortLifetime() {
        return Duration.ofSeconds(30);
    }

    /** Against the real kubectl, which a stand-in cannot check for the arguments that it does not take. */
    @Test
    void answersWhileTheClusterDoesAndTheTokenIsAccepted(@TempDir Path directory) throws Exception {
        var settings = TestCluster.settings(Duration.ofMinutes(2));
        assertTrue(new KubernetesRuntime(settings).answers());

        var refused = directory.resolve("kubeconfig");
        Files.writeString(refused, Files.readString(settings.kubeconfig()).replaceAll("token: .*", "token: ended"));
        var other = standIn(directory, "exec kubectl \"$@\" --kubeconfig='" + refused + "'");

        assertTrue(!new KubernetesRuntime(TestCluster.settings(
                        other, "asf-sandbox", "256m", Duration.ofMinutes(2), Duration.ofMinutes(2)))
                .answers());
    }

    @Test
    void failsWithTheReasonOfTheClusterAndLeavesNoPod() throws Exception {
        var settings = TestCluster.settings(
                "kubectl", "asf-sandbox", "256m", Duration.ofSeconds(20), Duration.ofMinutes(2));
        refused(new KubernetesRuntime(settings), "localhost/asf-test/none:1", "none:1");

        var unknown = TestCluster.settings(
                "kubectl", "asf-no-such-class", "256m", Duration.ofSeconds(20), Duration.ofMinutes(2));
        refused(new KubernetesRuntime(unknown), image(), "asf-no-such-class");

        var huge = TestCluster.settings(
                "kubectl", "asf-sandbox", "500g", Duration.ofSeconds(20), Duration.ofMinutes(2));
        refused(new KubernetesRuntime(huge), image(), "Insufficient memory");
    }

    @Test
    void refusesARuntimeClassWithTheUsualRuntime() throws Exception {
        var manifest = Files.createTempFile("asf-class-", ".yaml");
        Files.writeString(manifest, """
                apiVersion: node.k8s.io/v1
                kind: RuntimeClass
                metadata: {name: asf-test-usual}
                handler: runc
                scheduling: {nodeSelector: {asf.dev/sandbox: "true"}}
                """);
        TestCluster.admin("apply", "-f", manifest.toString());
        try {
            var settings = TestCluster.settings(
                    "kubectl", "asf-test-usual", "256m", Duration.ofMinutes(2), Duration.ofMinutes(2));

            refused(new KubernetesRuntime(settings), image(), "kernel of its node", "asf-test-usual", "on node asf-test-worker");
        } finally {
            TestCluster.admin("delete", "runtimeclass", "asf-test-usual");
            Files.delete(manifest);
        }
    }

    @Test
    void refusesARuntimeClassWithANetwork() throws Exception {
        var settings = TestCluster.settings(
                "kubectl", "asf-sandbox-egress", "256m", Duration.ofMinutes(2), Duration.ofMinutes(2));

        refused(new KubernetesRuntime(settings), image(), "has a network", "asf-sandbox-egress", "on node asf-test-worker");
    }

    @Test
    void refusesASandboxWhoseNodeNamesNoKernel(@TempDir Path tools) throws Exception {
        var silent = standIn(tools, "case \"$*\" in *' get node '*) echo '{}'; exit 0 ;; esac\nexec kubectl \"$@\"");
        var settings = TestCluster.settings(
                silent, "asf-sandbox", "256m", Duration.ofMinutes(2), Duration.ofMinutes(2));

        refused(new KubernetesRuntime(settings), image(), "cannot be checked");
    }

    @Test
    void getsAllOfALargeOutputWithAReaderSlowerThanTheCommand(@TempDir Path tools) throws Exception {
        var slow = standIn(tools, """
                case "$*" in
                    *' exec '*) kubectl "$@" | python3 -c 'import os, time
                while True:
                    data = os.read(0, 65536)
                    if not data: break
                    os.write(1, data)
                    time.sleep(0.02)' ;;
                    *) exec kubectl "$@" ;;
                esac""");
        var runtime = new KubernetesRuntime(TestCluster.settings(
                slow, "asf-sandbox", "256m", Duration.ofMinutes(2), Duration.ofMinutes(5)));
        var name = "asf-test-slow-" + UUID.randomUUID().toString().substring(0, 8);
        try {
            runtime.start(name, image(), head(), List.of());
            var size = 20 * 1024 * 1024;

            var made = runtime.runRaw(
                    name,
                    List.of("sh", "-c", "head -c " + size + " /dev/urandom > /tmp/big; sha256sum /tmp/big >&2; cat /tmp/big"),
                    null,
                    Duration.ofMinutes(2),
                    size);

            assertEquals(size, made.stdout().length);
            var sum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(made.stdout()));
            assertTrue(made.stderr().startsWith(sum), made.stderr());
            // No shell that waited to be read is left behind.
            var processes = runtime.run(name, new Program(List.of("ps", "-eo", "args"), null, Duration.ofSeconds(20), 10_000));
            assertTrue(processes.stdout().lines().noneMatch("sleep 600"::equals), processes.stdout());
        } finally {
            runtime.remove(name);
        }
    }

    @Test
    void passesBytesThroughUnchanged() throws Exception {
        var runtime = runtime(Duration.ofMinutes(5));
        var name = "asf-test-bytes-" + UUID.randomUUID().toString().substring(0, 8);
        try {
            runtime.start(name, image(), head(), List.of());
            var input = new byte[5 * 1024 * 1024];
            new java.util.Random(1).nextBytes(input);

            var echoed = runtime.runRaw(name, List.of("cat"), input, Duration.ofMinutes(1), input.length);

            assertArrayEquals(input, echoed.stdout());
        } finally {
            runtime.remove(name);
        }
    }

    private static String standIn(Path directory, String script) throws Exception {
        var tool = directory.resolve("kubectl-stand-in");
        Files.writeString(tool, "#!/bin/sh\n" + script + "\n");
        assertTrue(tool.toFile().setExecutable(true));
        return tool.toString();
    }

    /** No sandbox starts, the message says why, and nothing is left, so that nothing was uploaded either. */
    private void refused(KubernetesRuntime runtime, String image, String... reasons) throws Exception {
        var name = "asf-test-refused-" + UUID.randomUUID().toString().substring(0, 8);

        var failure = assertThrows(SandboxFailure.class, () -> runtime.start(name, image, head(), List.of()));

        assertEquals(Reason.UNAVAILABLE, failure.reason(), failure.getMessage());
        for (var reason : reasons) {
            assertTrue(failure.getMessage().contains(reason), failure.getMessage());
        }
        assertEquals("", TestCluster.left(name));
    }
}
