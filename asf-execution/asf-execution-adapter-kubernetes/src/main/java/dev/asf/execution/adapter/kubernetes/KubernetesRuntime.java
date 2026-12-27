package dev.asf.execution.adapter.kubernetes;

import static dev.asf.execution.adapter.kubernetes.SandboxManifests.BASE_ANNOTATION;
import static dev.asf.execution.adapter.kubernetes.SandboxManifests.CHECK_CONTAINER;
import static dev.asf.execution.adapter.kubernetes.SandboxManifests.CONTAINER;
import static dev.asf.execution.adapter.kubernetes.SandboxManifests.DOOR_CONTAINER;
import static dev.asf.execution.adapter.kubernetes.SandboxManifests.NAME_LABEL;
import static dev.asf.execution.adapter.kubernetes.SandboxManifests.PORT_ANNOTATION;
import static dev.asf.execution.adapter.kubernetes.SandboxManifests.PROXY_CONTAINER;
import static dev.asf.execution.adapter.kubernetes.SandboxManifests.proxyName;

import dev.asf.execution.adapter.process.DoorChannel;
import dev.asf.execution.adapter.process.Processes;
import dev.asf.execution.core.domain.model.Application;
import dev.asf.execution.core.domain.model.ApplicationRequest;
import dev.asf.execution.core.domain.model.ApplicationResponse;
import dev.asf.execution.adapter.process.ProxyRecords;
import dev.asf.execution.core.SandboxFailure;
import dev.asf.execution.core.SandboxFailure.Reason;
import dev.asf.execution.core.domain.model.EgressRecord;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.ProgramResult;
import dev.asf.execution.core.domain.model.RawResult;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ProcessBuilder.Redirect;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;

/**
 * Sandboxes as pods of a cluster, driven with {@code kubectl}. A pod has no privileges and a read-only system; only
 * the workspace and /tmp are writable, and both live in memory. It ends by itself when its lifetime is over.
 *
 * <p>Neither a runtime class nor a network rule is trusted. After a sandbox started, its kernel is compared with that
 * of its node, and without a list of hosts it must have no network at all; with a list, a container that runs before
 * the image of the repository tries the rules (see {@code NetworkCheck} of the proxy).
 *
 * <p>{@code kubectl exec} loses what is not yet read a few seconds after the command ended, and says nothing over one
 * of its protocols. So each command runs in a shell that prints an end marker and then waits to be read: output
 * without the marker is never a result.
 */
public class KubernetesRuntime implements ContainerRuntime {

    private static final Logger LOG = LoggerFactory.getLogger(KubernetesRuntime.class);
    private static final Duration MARGIN = Duration.ofSeconds(30);
    private static final Duration COPY_TIMEOUT = Duration.ofMinutes(10);
    private static final Duration KEPT_AFTER_END = Duration.ofHours(1);
    private static final String KERNEL_RELEASE = "/proc/sys/kernel/osrelease";
    private static final String UNREACHABLE = "Network is unreachable";
    /**
     * Runs a command ($4 and on) in directory $3 for at most $2 seconds, then marks the end of both outputs with $1
     * and waits: the adapter ends the shell once it has read the marks, and after 10 minutes it ends by itself.
     */
    private static final String WRAPPER = """
            marker=$1 seconds=$2
            cd "$3" && { shift 3; timeout -k 5 "$seconds" "$@"; }
            code=$?
            printf '\\n%s %d %d\\n' "$marker" "$code" "$$"
            printf '\\n%s\\n' "$marker" >&2
            exec sleep 600
            """;

    /** What a command printed up to its end, and how it exited. */
    private record Finished(int exitCode, Processes.Captured out, Processes.Captured err) {}

    private final ClusterSettings settings;
    private final SandboxManifests manifests;
    private final Kubectl kubectl;
    /** Per sandbox with a proxy: the highest sequence number returned by {@link #egress}. */
    private final Map<String, Long> cursors = new ConcurrentHashMap<>();
    /** Whether a sandbox has a proxy, found once per sandbox. */
    private final Map<String, Boolean> proxied = new ConcurrentHashMap<>();
    /** The open way into the door of a sandbox. */
    private final Map<String, DoorChannel> doors = new ConcurrentHashMap<>();

    public KubernetesRuntime(ClusterSettings settings) {
        this.settings = settings;
        this.manifests = new SandboxManifests(settings);
        this.kubectl = new Kubectl(settings);
        removeEnded();
    }

    @Override
    public boolean answers() {
        try {
            kubectl.must(Duration.ofSeconds(5), "get", "pods", "--output=name", "--request-timeout=4s");
            return true;
        } catch (SandboxFailure e) {
            return false;
        }
    }

    @Override
    public void start(String name, String image, String baseCommit, List<String> egress) {
        start(name, image, baseCommit, egress, null);
    }

    @Override
    public void startPreview(
            String name, String image, String baseCommit, List<String> egress, Application application) {
        start(name, image, baseCommit, egress, application);
    }

    private void start(String name, String image, String baseCommit, List<String> egress, Application application) {
        if (application != null && (settings.proxyImage() == null || settings.proxyImage().isBlank())) {
            throw new SandboxFailure(Reason.UNAVAILABLE, "No image is set for the door");
        }
        if (!egress.isEmpty() && (settings.proxyImage() == null || settings.proxyImage().isBlank())) {
            throw new SandboxFailure(Reason.UNAVAILABLE, "No image is set for the egress proxy");
        }
        removeEnded();
        try {
            if (egress.isEmpty()) {
                startWithoutNetwork(name, image, baseCommit, application);
            } else {
                startBehindProxy(name, image, baseCommit, egress, application);
            }
        } catch (RuntimeException e) {
            try {
                remove(name);
            } catch (SandboxFailure removing) {
                e.addSuppressed(removing);
            }
            throw e;
        }
    }

    private void startWithoutNetwork(String name, String image, String baseCommit, Application application) {
        create(name, manifests.sandbox(name, image, baseCommit, application), settings.runtimeClass());
        var pod = awaitRunning(name, settings.runtimeClass());
        var node = node(pod);
        checking(name, settings.runtimeClass(), node, () -> {
            requireOwnKernel(name, node);
            requireNoNetwork(name, pod.at("/status/hostIP").asString(""));
        });
        makeWorkspace(name);
    }

    private void startBehindProxy(
            String name, String image, String baseCommit, List<String> egress, Application application) {
        var lifetime = application == null ? settings.lifetime() : application.lifetime();
        var created = create(name, manifests.proxy(name, baseCommit, egress, lifetime), null);
        var proxy = awaitRunning(proxyName(name), null);
        var address = proxy.at("/status/podIP").asString("");
        if (address.isEmpty()) {
            throw new SandboxFailure(Reason.UNAVAILABLE, "The egress proxy has no address");
        }
        var owner = new SandboxManifests.Owner(proxyName(name), created.at("/metadata/uid").asString(""));
        // Before the sandbox, so that the rules are there when it starts.
        kubectl.createAll(manifests.policies(name, owner), MARGIN);
        create(
                name,
                manifests.sandboxBehindProxy(name, image, baseCommit, address, owner, application),
                settings.egressRuntimeClass());
        var pod = awaitRunning(name, settings.egressRuntimeClass());
        var node = node(pod);
        checking(name, settings.egressRuntimeClass(), node, () -> requireOwnKernel(name, node));
        makeWorkspace(name);
        proxied.put(name, true);
        cursors.put(name, 0L);
    }

    private JsonNode create(String name, Map<String, Object> manifest, String runtimeClass) {
        try {
            return kubectl.create(manifest, MARGIN);
        } catch (SandboxFailure e) {
            throw new SandboxFailure(
                    Reason.UNAVAILABLE, "Could not start sandbox %s%s: %s".formatted(
                            name, runtimeClass == null ? "" : " (runtime class " + runtimeClass + ")", e.getMessage()), e);
        }
    }

    /** The pod once its container runs; fails with the last reason that the cluster gives. */
    private JsonNode awaitRunning(String pod, String runtimeClass) {
        var deadline = System.nanoTime() + settings.startTimeout().toNanos();
        while (true) {
            var found = pod(pod);
            var phase = found.at("/status/phase").asString("");
            if (phase.equals("Running") && allRunning(found)) {
                return found;
            }
            var ended = phase.equals("Failed") || phase.equals("Succeeded") || found.isMissingNode();
            if (ended || System.nanoTime() >= deadline) {
                throw new SandboxFailure(
                        Reason.UNAVAILABLE,
                        "%s did not start%s%s: %s".formatted(
                                pod,
                                runtimeClass == null ? "" : " (runtime class " + runtimeClass + ")",
                                found.at("/spec/nodeName").isMissingNode()
                                        ? ""
                                        : " on node " + found.at("/spec/nodeName").asString(""),
                                reason(pod, found)));
            }
            sleep(Duration.ofMillis(300));
        }
    }

    private static boolean allRunning(JsonNode pod) {
        var statuses = pod.at("/status/containerStatuses");
        if (statuses.isEmpty()) {
            return false;
        }
        for (var status : statuses) {
            if (status.at("/state/running").isMissingNode()) {
                return false;
            }
        }
        return true;
    }

    /** The cluster lists the statuses of containers by name, so the one of a container is looked for. */
    private static JsonNode status(JsonNode pod, String container) {
        for (var status : pod.at("/status/containerStatuses")) {
            if (status.path("name").asString("").equals(container)) {
                return status;
            }
        }
        return pod.at("/status/containerStatuses/0");
    }

    /** Each kind of failure shows in one place only: the conditions, the containers or the events. */
    private String reason(String pod, JsonNode found) {
        var reasons = new ArrayList<String>();
        for (var status : found.at("/status/initContainerStatuses")) {
            if (status.at("/state/terminated/exitCode").asInt(0) != 0) {
                var log = kubectl.run(null, MARGIN, "logs", pod, "--container=" + CHECK_CONTAINER).stdout().strip();
                reasons.add("the check of the network failed: " + log);
            }
        }
        add(reasons, found.at("/status/reason").asString(""), found.at("/status/message").asString(""));
        for (var condition : found.at("/status/conditions")) {
            if (condition.path("status").asString("").equals("False")) {
                add(reasons, condition.path("reason").asString(""), condition.path("message").asString(""));
            }
        }
        for (var status : found.at("/status/containerStatuses")) {
            var waiting = status.at("/state/waiting");
            add(reasons, waiting.path("reason").asString(""), waiting.path("message").asString(""));
        }
        try {
            var events = kubectl.get(
                    MARGIN, "get", "events", "--field-selector=involvedObject.name=" + pod + ",type=Warning");
            var items = events.path("items");
            if (!items.isEmpty()) {
                var last = items.get(items.size() - 1);
                add(reasons, last.path("reason").asString(""), last.path("message").asString(""));
            }
        } catch (SandboxFailure e) {
            LOG.debug("Could not read the events of {}: {}", pod, e.getMessage());
        }
        return reasons.isEmpty() ? "the cluster gives no reason" : String.join("; ", reasons);
    }

    private static void add(List<String> reasons, String reason, String message) {
        if (!message.isEmpty()) {
            reasons.add(reason.isEmpty() ? message : reason + ": " + message);
        }
    }

    private String node(JsonNode pod) {
        return pod.at("/spec/nodeName").asString("");
    }

    /** Removes the sandbox unless each check passes, with a message that names the runtime class and the node. */
    private void checking(String name, String runtimeClass, String node, Runnable checks) {
        try {
            checks.run();
        } catch (SandboxFailure e) {
            var failure = new SandboxFailure(
                    Reason.UNAVAILABLE,
                    "No sandbox with runtime class %s on node %s: %s".formatted(runtimeClass, node, e.getMessage()),
                    e);
            LOG.warn("Refused sandbox {}: {}", name, failure.getMessage());
            throw failure;
        }
    }

    private void requireOwnKernel(String name, String node) {
        var inside = exec(name, "/", List.of("cat", KERNEL_RELEASE), null, MARGIN, 10_000);
        var own = inside.exitCode() == 0 ? inside.out().text().strip() : "";
        var of = kubectl.get(MARGIN, "get", "node", node).at("/status/nodeInfo/kernelVersion").asString("");
        if (own.isEmpty() || of.isEmpty()) {
            throw new SandboxFailure(Reason.UNAVAILABLE, "the isolation of the sandbox cannot be checked: the "
                    + (own.isEmpty() ? "sandbox" : "node") + " names no kernel");
        }
        if (own.equals(of)) {
            throw new SandboxFailure(
                    Reason.UNAVAILABLE, "the sandbox has the kernel of its node, so it is not isolated");
        }
    }

    /** A refusal or a timeout would mean that there is a network, which only drops or rejects. */
    private void requireNoNetwork(String name, String node) {
        for (var address : new String[] {node.contains(":") ? "[" + node + "]" : node, "[2001:db8::1]"}) {
            var probe = exec(
                    name,
                    "/",
                    List.of("sh", "-c", "LC_ALL=C git ls-remote \"git://$1/x\" 2>&1", "sh", address),
                    null,
                    Duration.ofSeconds(10),
                    10_000);
            var said = probe.out().text().strip();
            if (address.isEmpty() || !said.contains(UNREACHABLE)) {
                throw new SandboxFailure(
                        Reason.UNAVAILABLE,
                        "the sandbox has a network: a connection to %s did not fail as without one (%s)"
                                .formatted(address, said));
            }
        }
    }

    private void makeWorkspace(String name) {
        var made = exec(name, "/", List.of("mkdir", WORKSPACE), null, MARGIN, 10_000);
        if (made.exitCode() != 0) {
            throw new SandboxFailure(Reason.UNAVAILABLE, "Could not make the workspace: " + made.err().text());
        }
    }

    private JsonNode pod(String pod) {
        return kubectl.get(MARGIN, "get", "pod", pod, "--ignore-not-found");
    }

    @Override
    public Optional<String> baseCommit(String name) {
        var pod = pod(name);
        // A pod that is being removed, such as one of a lost node, is gone, and so is one whose container ended.
        if (!pod.at("/status/phase").asString("").equals("Running")
                || !pod.at("/metadata/deletionTimestamp").isMissingNode()
                || !status(pod, pod.at("/metadata/labels").path(SandboxManifests.ROLE_LABEL).asString("")
                                        .equals("proxy") ? PROXY_CONTAINER : CONTAINER)
                                .at("/state/terminated")
                                .isMissingNode()) {
            return Optional.empty();
        }
        return Optional.of(pod.at("/metadata/annotations").path(BASE_ANNOTATION).asString(""));
    }

    @Override
    public void upload(String name, Path directory) {
        var pack = new ProcessBuilder("tar", "-C", directory.toString(), "-cf", "-", ".")
                .redirectError(Redirect.DISCARD);
        Process packing = null;
        try {
            packing = pack.start();
            var unpacked = exec(
                    name,
                    "/",
                    List.of("tar", "-C", WORKSPACE, "-xf", "-"),
                    packing.getInputStream(),
                    COPY_TIMEOUT,
                    10_000);
            if (unpacked.exitCode() != 0
                    || !packing.waitFor(1, TimeUnit.MINUTES)
                    || packing.exitValue() != 0) {
                throw new SandboxFailure(
                        Reason.UNAVAILABLE, "Could not copy the repository; it may not fit in the workspace");
            }
        } catch (IOException e) {
            throw new SandboxFailure(Reason.UNAVAILABLE, "Could not copy the repository", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SandboxFailure(Reason.UNAVAILABLE, "Interrupted", e);
        } finally {
            if (packing != null) {
                packing.destroyForcibly();
            }
        }
    }

    @Override
    public ProgramResult run(String name, Program command) {
        var stdin = command.stdin() == null ? null : command.stdin().getBytes(StandardCharsets.UTF_8);
        var finished = exec(
                name, WORKSPACE, command.arguments(), input(stdin), command.timeout(), command.maxOutputBytes());
        // 124 is what "timeout" returns; 137 means it had to kill the command.
        var timedOut = finished.exitCode() == 124 || finished.exitCode() == 137;
        return new ProgramResult(
                finished.exitCode(),
                finished.out().text(),
                finished.err().text(),
                finished.out().truncated() || finished.err().truncated(),
                timedOut);
    }

    @Override
    public RawResult runRaw(String name, List<String> command, byte[] stdin, Duration timeout, int maxOutputBytes) {
        var finished = exec(name, WORKSPACE, command, input(stdin), timeout, maxOutputBytes);
        return new RawResult(
                finished.exitCode(), finished.out().bytes(), finished.err().text(), finished.out().truncated());
    }

    private static InputStream input(byte[] stdin) {
        return stdin == null ? null : new ByteArrayInputStream(stdin);
    }

    /** Runs a command once. It is never repeated: it may have run. */
    private Finished exec(
            String name, String directory, List<String> command, InputStream stdin, Duration timeout, int max) {
        var seconds = Math.max(1, timeout.toSeconds());
        var marker = "asf-end-" + UUID.randomUUID();
        var arguments = new ArrayList<>(kubectl.command("exec", name, "--container=" + CONTAINER));
        if (stdin != null) {
            arguments.add("--stdin");
        }
        arguments.addAll(List.of("--", "sh", "-c", WRAPPER, "sh", marker, "" + seconds, directory));
        arguments.addAll(command);
        Processes.Marked output;
        try {
            output = Processes.runToMarker(
                    arguments, Map.of(), stdin, marker, Duration.ofSeconds(seconds).plus(MARGIN), max);
        } catch (SandboxFailure e) {
            throw broken(name, e.getMessage(), e);
        }
        var end = output.end().map(line -> line.split(" ")).filter(fields -> fields.length == 2);
        if (end.isEmpty()) {
            throw broken(
                    name,
                    "the command did not report its end; the connection to the cluster may have broken off: "
                            + output.err().text().strip(),
                    null);
        }
        release(name, end.get()[1]);
        return new Finished(Integer.parseInt(end.get()[0]), output.out(), output.err());
    }

    /** A sandbox that is gone is lost; otherwise the same request may succeed later. */
    private SandboxFailure broken(String name, String message, Throwable cause) {
        // The cluster knows that a container ended a moment before the status of its pod says so.
        var ended = message.contains("container not found")
                || message.contains("a completed pod")
                // What containerd says when the container ended while the command was sent to it.
                || message.contains("failed to exec in container")
                // What gVisor says when the sandbox itself died under the command, as it does at a limit of processes.
                || message.contains("containerManager.WaitPID");
        var deadline = System.nanoTime() + (ended ? Duration.ofSeconds(15).toNanos() : 0);
        while (baseCommit(name).isPresent() && System.nanoTime() < deadline) {
            sleep(Duration.ofMillis(300));
        }
        if (baseCommit(name).isEmpty()) {
            return new SandboxFailure(Reason.LOST, "The sandbox no longer exists", cause);
        }
        return new SandboxFailure(Reason.UNAVAILABLE, message, cause);
    }

    /** Ends the shell that waited to be read. If that fails, it ends by itself. */
    private void release(String name, String process) {
        try {
            kubectl.run(
                    null, MARGIN, "exec", name, "--container=" + CONTAINER, "--", "sh", "-c",
                    "kill \"$1\" 2>/dev/null; true", "sh", process);
        } catch (SandboxFailure e) {
            LOG.debug("Could not end a finished shell of {}: {}", name, e.getMessage());
        }
    }

    @Override
    public ApplicationResponse request(String name, ApplicationRequest request) {
        return door(name).request(request);
    }

    /** The one {@code exec} into the door of a sandbox, opened anew once it broke. */
    private synchronized DoorChannel door(String name) {
        var door = doors.get(name);
        if (door != null && door.isOpen()) {
            return door;
        }
        if (door != null) {
            door.close();
            doors.remove(name);
        }
        if (baseCommit(name).isEmpty()) {
            throw new SandboxFailure(Reason.LOST, "The sandbox no longer exists");
        }
        var port = pod(name).at("/metadata/annotations").path(PORT_ANNOTATION).asString("");
        if (!port.matches("[0-9]{1,5}")) {
            throw new SandboxFailure(Reason.REJECTED, "The sandbox has no application");
        }
        var command = new ArrayList<>(kubectl.command("exec", name, "--container=" + DOOR_CONTAINER, "--stdin"));
        command.addAll(List.of("--", "java", "-Xmx48m", "-jar", "/app/app.jar", "door", "127.0.0.1", port));
        var opened = DoorChannel.open(command);
        doors.put(name, opened);
        return opened;
    }

    @Override
    public synchronized List<EgressRecord> egress(String name) {
        if (!hasProxy(name)) {
            return List.of();
        }
        var cursor = cursors.getOrDefault(name, 0L);
        var records = read(name).stream().filter(r -> r.sequence() > cursor).toList();
        if (!records.isEmpty()) {
            var missing = records.getFirst().sequence() - cursor - 1;
            // Only the newest log file of a pod can be read.
            if (missing > 0 && cursors.containsKey(name)) {
                LOG.warn("{} records of the egress proxy of {} were lost before they were read", missing, name);
            }
            cursors.put(name, records.getLast().sequence());
        }
        return records;
    }

    private boolean hasProxy(String name) {
        return proxied.computeIfAbsent(name, n -> !pod(proxyName(n)).isMissingNode());
    }

    /** All records that the log of the proxy still holds; none if it has already gone. */
    private List<EgressRecord> read(String name) {
        var output = kubectl.run(null, MARGIN, "logs", proxyName(name), "--container=" + PROXY_CONTAINER);
        return output.exitCode() == 0 ? ProxyRecords.parse(output.stdout()) : List.of();
    }

    @Override
    public void remove(String name) {
        if (hasProxy(name)) {
            var cursor = cursors.getOrDefault(name, 0L);
            var lost = read(name).stream().filter(r -> r.sequence() > cursor).count();
            if (lost > 0) {
                LOG.warn("Removing the egress proxy of {} with {} records that were never returned", name, lost);
            }
        }
        var door = doors.remove(name);
        if (door != null) {
            door.close();
        }
        var selector = "--selector=" + NAME_LABEL + "=" + name;
        // Without a grace period, and waits until the cluster no longer has them.
        kubectl.must(
                Duration.ofMinutes(2),
                "delete", "pods,networkpolicies", selector, "--ignore-not-found", "--grace-period=0", "--force",
                "--wait=true", "--timeout=90s");
        var deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        while (!kubectl.must(MARGIN, "get", "pods,networkpolicies", selector, "--output=name").isBlank()) {
            if (System.nanoTime() >= deadline) {
                throw new SandboxFailure(Reason.UNAVAILABLE, "The cluster did not remove sandbox " + name);
            }
            sleep(Duration.ofMillis(300));
        }
        cursors.remove(name);
        proxied.remove(name);
    }

    /** Ended pods stay on a cluster. Those of a sandbox of which all ended more than an hour ago are removed. */
    void removeEnded() {
        try {
            var pods = kubectl.get(MARGIN, "get", "pods", "--selector=" + NAME_LABEL);
            var ended = new HashMap<String, Boolean>();
            var before = Instant.now().minus(KEPT_AFTER_END);
            for (var pod : pods.path("items")) {
                var sandbox = pod.at("/metadata/labels").path(NAME_LABEL).asString("");
                ended.merge(sandbox, endedBefore(pod, before), Boolean::logicalAnd);
            }
            ended.forEach((sandbox, all) -> {
                if (all) {
                    remove(sandbox);
                }
            });
        } catch (SandboxFailure e) {
            LOG.warn("Could not remove the pods of ended sandboxes: {}", e.getMessage());
        }
    }

    /** An evicted pod can lack the time at which its containers ended; its start is then what there is. */
    static boolean endedBefore(JsonNode pod, Instant before) {
        var phase = pod.at("/status/phase").asString("");
        if (!phase.equals("Succeeded") && !phase.equals("Failed")) {
            return false;
        }
        Instant ended = null;
        for (var status : pod.at("/status/containerStatuses")) {
            var finished = status.at("/state/terminated/finishedAt").asString("");
            if (!finished.isEmpty()) {
                var at = Instant.parse(finished);
                ended = ended == null || at.isAfter(ended) ? at : ended;
            }
        }
        if (ended == null) {
            var started = pod.at("/status/startTime").asString(pod.at("/metadata/creationTimestamp").asString(""));
            ended = started.isEmpty() ? null : Instant.parse(started);
        }
        return ended != null && ended.isBefore(before);
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SandboxFailure(Reason.UNAVAILABLE, "Interrupted", e);
        }
    }
}
