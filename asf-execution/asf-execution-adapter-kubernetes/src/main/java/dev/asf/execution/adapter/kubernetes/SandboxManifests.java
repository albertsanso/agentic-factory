package dev.asf.execution.adapter.kubernetes;

import dev.asf.execution.core.domain.model.Application;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What is created on the cluster for a sandbox, as maps that become JSON. Nothing of the environment of this process
 * is in them.
 */
final class SandboxManifests {

    static final String NAME_LABEL = "asf.dev/sandbox-name";
    static final String ROLE_LABEL = "asf.dev/role";
    static final String BASE_ANNOTATION = "asf.dev/base-commit";
    static final String CONTAINER = "sandbox";
    static final String PROXY_CONTAINER = "proxy";
    static final String CHECK_CONTAINER = "network";
    static final String DOOR_CONTAINER = "door";
    static final String PORT_ANNOTATION = "asf.dev/application-port";
    static final int PROXY_PORT = 3128;
    static final int WITNESS_PORT = 3129;
    private static final int KUBELET_PORT = 10250;
    /** How long after its lifetime the cluster ends a pod that did not end by itself. */
    private static final long GRACE_SECONDS = 60;

    /** The pod that owns what belongs to a sandbox, so that the cluster removes all of it with that pod. */
    record Owner(String name, String uid) {}

    private final ClusterSettings settings;

    SandboxManifests(ClusterSettings settings) {
        this.settings = settings;
    }

    static String proxyName(String name) {
        return name + "-egress";
    }

    /** A sandbox without a list of hosts: its runtime class gives it no network. */
    Map<String, Object> sandbox(String name, String image, String baseCommit) {
        return sandbox(name, image, baseCommit, (Application) null);
    }

    /** With an {@code application}, the pod has a door beside the sandbox, and lives as long as it says. */
    Map<String, Object> sandbox(String name, String image, String baseCommit, Application application) {
        var spec = sandboxSpec(settings.runtimeClass(), image, Map.of(), application);
        return port(pod(name, name, "sandbox", baseCommit, spec, null), application);
    }

    /**
     * A sandbox with a list of hosts: its way out is the proxy at {@code proxy}, without DNS. Before its image runs,
     * a container with the image of the proxy tries the network rules.
     */
    Map<String, Object> sandboxBehindProxy(String name, String image, String baseCommit, String proxy, Owner owner) {
        return sandboxBehindProxy(name, image, baseCommit, proxy, owner, null);
    }

    Map<String, Object> sandboxBehindProxy(
            String name, String image, String baseCommit, String proxy, Owner owner, Application application) {
        var url = "http://" + proxy + ":" + PROXY_PORT;
        var environment = new LinkedHashMap<String, String>();
        for (var variable : List.of("HTTPS_PROXY", "HTTP_PROXY", "https_proxy", "http_proxy")) {
            environment.put(variable, url);
        }
        // The proxy refuses the sandbox's own servers, as it does every private address.
        environment.put("NO_PROXY", ContainerRuntime.NOT_PROXIED);
        environment.put("no_proxy", ContainerRuntime.NOT_PROXIED);
        var spec = sandboxSpec(settings.egressRuntimeClass(), image, environment, application);
        spec.put("dnsPolicy", "None");
        spec.put("dnsConfig", Map.of("nameservers", List.of("127.0.0.1")));
        spec.put("initContainers", List.of(map(
                "name", CHECK_CONTAINER,
                "image", settings.proxyImage(),
                "command", List.of(
                        "java", "-Xmx32m", "-jar", "/app/app.jar", "check", proxy, "" + PROXY_PORT,
                        "" + WITNESS_PORT, "$(NODE_IP)", "" + KUBELET_PORT),
                "env", List.of(map(
                        "name", "NODE_IP",
                        "valueFrom", map("fieldRef", map("fieldPath", "status.hostIP")))),
                "securityContext", containerSecurity(),
                "resources", resources("96Mi", "1", settings.cpuRequest()))));
        return port(pod(name, name, "sandbox", baseCommit, spec, owner), application);
    }

    /** The proxy of a sandbox, with the usual runtime, as it needs the network of the cluster. */
    Map<String, Object> proxy(String name, String baseCommit, List<String> egress) {
        return proxy(name, baseCommit, egress, settings.lifetime());
    }

    Map<String, Object> proxy(String name, String baseCommit, List<String> egress, Duration sandboxLifetime) {
        var lifetime = sandboxLifetime.toSeconds() + GRACE_SECONDS;
        var command = new ArrayList<String>(List.of(
                "java", "-Xmx48m", "-jar", "/app/app.jar", "--witness=" + WITNESS_PORT, "" + PROXY_PORT,
                "" + lifetime));
        command.addAll(egress);
        var spec = podSpec(lifetime + GRACE_SECONDS, 10001);
        spec.put("containers", List.of(map(
                "name", PROXY_CONTAINER,
                "image", settings.proxyImage(),
                "command", command,
                "securityContext", containerSecurity(),
                "resources", resources("96Mi", "1", "50m"),
                "volumeMounts", List.of(mount("tmp", "/tmp")))));
        spec.put("volumes", List.of(volume("tmp", "16Mi")));
        return pod(proxyName(name), name, "proxy", baseCommit, spec, null);
    }

    /** The two rules of a sandbox with a list of hosts, beside those of the namespace. */
    Map<String, Object> policies(String name, Owner owner) {
        var sandbox = map("matchLabels", map(NAME_LABEL, name, ROLE_LABEL, "sandbox"));
        var proxy = map("matchLabels", map(NAME_LABEL, name, ROLE_LABEL, "proxy"));
        var toProxy = policy(name, name, owner, map(
                "podSelector", sandbox,
                "policyTypes", List.of("Egress"),
                "egress", List.of(map("to", List.of(map("podSelector", proxy)), "ports", ports(PROXY_PORT)))));
        var fromSandbox = policy(proxyName(name), name, owner, map(
                "podSelector", proxy,
                "policyTypes", List.of("Ingress"),
                "ingress", List.of(map(
                        "from", List.of(map("podSelector", sandbox)), "ports", ports(PROXY_PORT, WITNESS_PORT)))));
        return map("apiVersion", "v1", "kind", "List", "items", List.of(toProxy, fromSandbox));
    }

    private static List<Object> ports(int... ports) {
        var result = new ArrayList<>();
        for (var port : ports) {
            result.add(map("protocol", "TCP", "port", port));
        }
        return result;
    }

    private Map<String, Object> policy(String policy, String sandbox, Owner owner, Map<String, Object> spec) {
        return map(
                "apiVersion", "networking.k8s.io/v1",
                "kind", "NetworkPolicy",
                "metadata", metadata(policy, sandbox, null, null, owner),
                "spec", spec);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> port(Map<String, Object> pod, Application application) {
        if (application != null) {
            var annotations = (Map<String, Object>) ((Map<String, Object>) pod.get("metadata")).get("annotations");
            annotations.put(PORT_ANNOTATION, "" + application.port());
        }
        return pod;
    }

    private Map<String, Object> sandboxSpec(
            String runtimeClass, String image, Map<String, String> environment, Application application) {
        var variables = new ArrayList<>();
        variables.add(map("name", "HOME", "value", "/tmp"));
        environment.forEach((name, value) -> variables.add(map("name", name, "value", value)));
        var lifetime = (application == null ? settings.lifetime() : application.lifetime()).toSeconds();
        var spec = podSpec(lifetime + GRACE_SECONDS, 1000);
        spec.put("runtimeClassName", runtimeClass);
        // The pause container is then the first process of the sandbox, and reaps what is left.
        spec.put("shareProcessNamespace", true);
        var size = ClusterSettings.quantity(settings.workspaceSize());
        var containers = new ArrayList<>();
        containers.add(map(
                "name", CONTAINER,
                "image", image,
                "command", List.of("sleep", "" + lifetime),
                "env", variables,
                "securityContext", containerSecurity(),
                "resources", resources(
                        ClusterSettings.quantity(settings.memory()), settings.cpus(), settings.cpuRequest()),
                "volumeMounts", List.of(mount("workspace", "/workspace"), mount("tmp", "/tmp"))));
        if (application != null) {
            // Under a user of its own, as the containers share their processes.
            var security = containerSecurity();
            security.put("runAsUser", 10001);
            security.put("runAsGroup", 10001);
            containers.add(map(
                    "name", DOOR_CONTAINER,
                    "image", settings.proxyImage(),
                    "command", List.of("sleep", "" + (lifetime + GRACE_SECONDS)),
                    "securityContext", security,
                    "resources", resources("96Mi", "1", "50m"),
                    "volumeMounts", List.of(mount("door-tmp", "/tmp"))));
        }
        spec.put("containers", containers);
        spec.put("volumes", application == null
                ? List.of(volume("workspace", size), volume("tmp", size))
                : List.of(volume("workspace", size), volume("tmp", size), volume("door-tmp", "16Mi")));
        return spec;
    }

    private static Map<String, Object> podSpec(long deadline, int user) {
        return map(
                "restartPolicy", "Never",
                "automountServiceAccountToken", false,
                "enableServiceLinks", false,
                "activeDeadlineSeconds", deadline,
                // So that a pod of a lost node is removed without waiting for that node.
                "terminationGracePeriodSeconds", 0,
                "tolerations", List.of(
                        toleration("node.kubernetes.io/not-ready"), toleration("node.kubernetes.io/unreachable")),
                "securityContext", map(
                        "runAsNonRoot", true,
                        "runAsUser", user,
                        "runAsGroup", user,
                        "fsGroup", user,
                        "seccompProfile", map("type", "RuntimeDefault")));
    }

    private static Map<String, Object> toleration(String key) {
        return map("key", key, "operator", "Exists", "effect", "NoExecute", "tolerationSeconds", 30);
    }

    private static Map<String, Object> containerSecurity() {
        return map(
                "allowPrivilegeEscalation", false,
                "readOnlyRootFilesystem", true,
                "capabilities", map("drop", List.of("ALL")));
    }

    /** All memory is requested, as the workspace is in memory, so that a node is never overfilled. */
    private static Map<String, Object> resources(String memory, String cpus, String cpuRequest) {
        var request = millis(cpuRequest) > millis(cpus) ? cpus : cpuRequest;
        return map(
                "requests", map("memory", memory, "cpu", request),
                "limits", map("memory", memory, "cpu", cpus));
    }

    private static double millis(String cpus) {
        return cpus.endsWith("m")
                ? Double.parseDouble(cpus.substring(0, cpus.length() - 1))
                : Double.parseDouble(cpus) * 1000;
    }

    private static Map<String, Object> mount(String name, String path) {
        return map("name", name, "mountPath", path);
    }

    private static Map<String, Object> volume(String name, String size) {
        return map("name", name, "emptyDir", map("medium", "Memory", "sizeLimit", size));
    }

    private Map<String, Object> pod(
            String pod, String sandbox, String role, String baseCommit, Map<String, Object> spec, Owner owner) {
        return map(
                "apiVersion", "v1",
                "kind", "Pod",
                "metadata", metadata(pod, sandbox, role, baseCommit, owner),
                "spec", spec);
    }

    private Map<String, Object> metadata(String name, String sandbox, String role, String baseCommit, Owner owner) {
        var labels = map(NAME_LABEL, sandbox);
        if (role != null) {
            labels.put(ROLE_LABEL, role);
        }
        var metadata = map("name", name, "namespace", settings.namespace(), "labels", labels);
        if (baseCommit != null) {
            metadata.put("annotations", map(BASE_ANNOTATION, baseCommit));
        }
        if (owner != null) {
            metadata.put("ownerReferences", List.of(map(
                    "apiVersion", "v1", "kind", "Pod", "name", owner.name(), "uid", owner.uid())));
        }
        return metadata;
    }

    /** A map in the order given, so that what is sent reads like a manifest. */
    private static Map<String, Object> map(Object... keysAndValues) {
        var map = new LinkedHashMap<String, Object>();
        for (var i = 0; i < keysAndValues.length; i += 2) {
            map.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
    }
}
