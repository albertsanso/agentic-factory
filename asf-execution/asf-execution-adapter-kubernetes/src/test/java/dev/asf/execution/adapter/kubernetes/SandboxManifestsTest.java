package dev.asf.execution.adapter.kubernetes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.execution.core.domain.model.Application;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class SandboxManifestsTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final ClusterSettings SETTINGS = new ClusterSettings(
            "kubectl", Path.of("/secrets/kubeconfig"), "asf-sandboxes", "asf-sandbox", "asf-sandbox-egress", "500m",
            Duration.ofMinutes(4), "4g", "2", "2g", Duration.ofHours(2), "registry.test/egress-proxy:1");
    private static final SandboxManifests MANIFESTS = new SandboxManifests(SETTINGS);

    @Test
    void hardensThePodOfASandbox() {
        var pod = JSON.valueToTree(MANIFESTS.sandbox("asf-1", "registry.test/build", "abc"));
        var spec = pod.path("spec");
        var container = spec.path("containers").get(0);

        assertEquals("asf-1", pod.at("/metadata/name").asString());
        assertEquals("abc", pod.at("/metadata/annotations").path("asf.dev/base-commit").asString());
        assertEquals("asf-sandbox", spec.path("runtimeClassName").asString());
        assertEquals("registry.test/build", container.path("image").asString());
        assertEquals(1000, spec.at("/securityContext/runAsUser").asInt());
        assertTrue(spec.at("/securityContext/runAsNonRoot").asBoolean());
        assertEquals("RuntimeDefault", spec.at("/securityContext/seccompProfile/type").asString());
        assertFalse(container.at("/securityContext/allowPrivilegeEscalation").asBoolean(true));
        assertTrue(container.at("/securityContext/readOnlyRootFilesystem").asBoolean());
        assertEquals("ALL", container.at("/securityContext/capabilities/drop/0").asString());
        for (var volume : spec.path("volumes")) {
            assertEquals("Memory", volume.at("/emptyDir/medium").asString());
            assertEquals("2Gi", volume.at("/emptyDir/sizeLimit").asString());
        }
        assertEquals(List.of("/workspace", "/tmp"), container.path("volumeMounts").valueStream()
                .map(mount -> mount.path("mountPath").asString()).toList());
        assertFalse(spec.path("automountServiceAccountToken").asBoolean(true));
        assertFalse(spec.path("enableServiceLinks").asBoolean(true));
        assertEquals("Never", spec.path("restartPolicy").asString());
        assertEquals(0, spec.path("terminationGracePeriodSeconds").asInt(-1));
        assertTrue(spec.path("shareProcessNamespace").asBoolean());
        assertEquals("4Gi", container.at("/resources/requests/memory").asString());
        assertEquals("4Gi", container.at("/resources/limits/memory").asString());
        assertEquals("500m", container.at("/resources/requests/cpu").asString());
        assertEquals("2", container.at("/resources/limits/cpu").asString());
        assertEquals("[\"sleep\",\"7200\"]", container.path("command").toString());
        assertEquals(7260, spec.path("activeDeadlineSeconds").asInt());
        assertEquals(30, spec.path("tolerations").get(1).path("tolerationSeconds").asInt());
    }

    @Test
    void asksForNoMoreProcessorThanItAllows() {
        var settings = new ClusterSettings(
                "kubectl", Path.of("k"), "n", "a", "b", "500m", Duration.ofMinutes(1), "256m", "0.25", "64m",
                Duration.ofMinutes(1), null);

        var resources = JSON.valueToTree(new SandboxManifests(settings).sandbox("asf-1", "i", "abc"))
                .at("/spec/containers/0/resources");

        assertEquals("0.25", resources.at("/requests/cpu").asString());
        assertEquals("256Mi", resources.at("/limits/memory").asString());
    }

    @Test
    void putsASandboxWithAListBehindItsProxyWithoutDnsAndWithTheCheckFirst() {
        var owner = new SandboxManifests.Owner("asf-1-egress", "uid-1");
        var pod = JSON.valueToTree(MANIFESTS.sandboxBehindProxy("asf-1", "i", "abc", "10.0.0.7", owner));
        var spec = pod.path("spec");

        assertEquals("asf-sandbox-egress", spec.path("runtimeClassName").asString());
        assertEquals("None", spec.path("dnsPolicy").asString());
        assertEquals("127.0.0.1", spec.at("/dnsConfig/nameservers/0").asString());
        assertEquals("uid-1", pod.at("/metadata/ownerReferences/0/uid").asString());
        assertTrue(spec.at("/containers/0/env").toString().contains("\"HTTPS_PROXY\",\"value\":\"http://10.0.0.7:3128\""));
        assertTrue(spec.at("/containers/0/env").toString().contains("\"NO_PROXY\",\"value\":\"localhost,127.0.0.1\""));
        var check = spec.path("initContainers").get(0);
        assertEquals("registry.test/egress-proxy:1", check.path("image").asString());
        assertTrue(check.path("command").toString().endsWith("\"check\",\"10.0.0.7\",\"3128\",\"3129\",\"$(NODE_IP)\",\"10250\"]"));
        assertEquals("status.hostIP", check.at("/env/0/valueFrom/fieldRef/fieldPath").asString());
        assertFalse(check.at("/securityContext/allowPrivilegeEscalation").asBoolean(true));
    }

    @Test
    void startsTheProxyWithTheUsualRuntimeAndAWitness() {
        var pod = JSON.valueToTree(MANIFESTS.proxy("asf-1", "abc", List.of("example.com", "pypi.org:443")));

        assertEquals("asf-1-egress", pod.at("/metadata/name").asString());
        assertTrue(pod.at("/spec/runtimeClassName").isMissingNode());
        assertEquals(10001, pod.at("/spec/securityContext/runAsUser").asInt());
        assertTrue(pod.at("/spec/containers/0/command").toString()
                .endsWith("\"--witness=3129\",\"3128\",\"7260\",\"example.com\",\"pypi.org:443\"]"));
    }

    @Test
    void letsTheSandboxReachItsProxyOnOnePortAndTheProxyAcceptItOnTwo() {
        var owner = new SandboxManifests.Owner("asf-1-egress", "uid-1");
        var items = JSON.valueToTree(MANIFESTS.policies("asf-1", owner)).path("items");

        assertEquals("[\"Egress\"]", items.get(0).at("/spec/policyTypes").toString());
        assertEquals(List.of(3128), ports(items.get(0).at("/spec/egress/0/ports")));
        assertEquals("[\"Ingress\"]", items.get(1).at("/spec/policyTypes").toString());
        assertEquals(List.of(3128, 3129), ports(items.get(1).at("/spec/ingress/0/ports")));
    }

    private static List<Integer> ports(JsonNode ports) {
        return ports.valueStream().map(port -> port.path("port").asInt()).toList();
    }

    @Test
    void putsADoorWithoutATokenAndWithNoMoreRightsThanTheProxyBesideAnApplication() {
        var application = new Application(8080, Duration.ofHours(5));
        var pod = JSON.valueToTree(MANIFESTS.sandbox("asf-1", "i", "abc", application));
        var spec = pod.path("spec");
        var door = spec.path("containers").get(1);
        var proxy = JSON.valueToTree(MANIFESTS.proxy("asf-1", "abc", List.of("example.com"))).at("/spec/containers/0");

        assertEquals("8080", pod.at("/metadata/annotations").path("asf.dev/application-port").asString());
        assertEquals("door", door.path("name").asString());
        assertEquals("registry.test/egress-proxy:1", door.path("image").asString());
        assertFalse(spec.path("automountServiceAccountToken").asBoolean(true));
        assertEquals(10001, door.at("/securityContext/runAsUser").asInt());
        for (var right : List.of("allowPrivilegeEscalation", "readOnlyRootFilesystem", "capabilities")) {
            assertEquals(proxy.path("securityContext").path(right), door.path("securityContext").path(right), right);
        }
        assertEquals(proxy.at("/resources/limits/memory"), door.at("/resources/limits/memory"));
        assertTrue(door.path("ports").isMissingNode());
        // Both live as long as the application says, not as long as other sandboxes.
        assertEquals("[\"sleep\",\"18000\"]", spec.path("containers").get(0).path("command").toString());
        assertEquals("[\"sleep\",\"18060\"]", door.path("command").toString());
        assertEquals(18060, spec.path("activeDeadlineSeconds").asInt());
    }

    @Test
    void holdsNothingOfTheEnvironmentOfThisProcess() {
        var owner = new SandboxManifests.Owner("asf-1-egress", "uid-1");
        var all = List.of(
                        MANIFESTS.sandbox("asf-1", "i", "abc"),
                        MANIFESTS.sandboxBehindProxy("asf-1", "i", "abc", "10.0.0.7", owner),
                        MANIFESTS.proxy("asf-1", "abc", List.of("example.com")))
                .stream()
                .map(JSON::writeValueAsString)
                .reduce("", String::concat);

        assertFalse(all.contains(System.getProperty("user.home")));
        assertFalse(all.contains("kubeconfig"));
        // Variables of this process that would tell something about its machine.
        for (var name : List.of("PATH", "USER", "JAVA_HOME")) {
            var value = System.getenv(name);
            if (value != null && value.length() > 3) {
                assertFalse(all.contains(value), name);
            }
        }
    }
}
