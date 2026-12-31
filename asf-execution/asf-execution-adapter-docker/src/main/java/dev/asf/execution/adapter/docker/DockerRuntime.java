package dev.asf.execution.adapter.docker;

import java.nio.charset.StandardCharsets;
import dev.asf.execution.core.domain.model.RawResult;
import dev.asf.execution.core.SandboxFailure;
import dev.asf.execution.core.SandboxFailure.Reason;
import dev.asf.execution.core.domain.model.EgressRecord;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.ProgramResult;
import dev.asf.execution.adapter.process.DoorChannel;
import dev.asf.execution.adapter.process.Processes;
import dev.asf.execution.core.domain.model.Application;
import dev.asf.execution.core.domain.model.ApplicationRequest;
import dev.asf.execution.core.domain.model.ApplicationResponse;
import dev.asf.execution.adapter.process.ProxyRecords;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import java.io.IOException;
import java.lang.ProcessBuilder.Redirect;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Drives containers through the command line of Docker or Podman. A container has no network, no
 * privileges and a read-only system; only the workspace and /tmp are writable, and both live in memory. It
 * ends by itself when its lifetime is over, so nothing has to clean up after a crash.
 *
 * <p>With {@link Isolation#ownKernel} a sandbox is started with a runtime that gives it a kernel of its own. That the
 * runtime was asked for says nothing: Podman ignores it over its Docker API without an error. So each new sandbox
 * is checked before anything enters it, and removed if its kernel is that of the host or cannot be read.
 *
 * <p>For a repository with an allow-list the container is on a network of its own, internal and without a
 * route out, together with a proxy container of its own ({@code <name>-egress}). Only the proxy is also on the
 * shared outbound network. The proxy lets through the listed hosts and writes one line per decision to its log,
 * which {@link #egress} reads. The network has no address of the host and the sandbox no IPv6, as the host would
 * answer there although there is no route out.
 *
 * <p>A sandbox for a preview is on such a network too, also without a list, together with a door
 * ({@code <name>-door}): the only container that reaches its application. Requests go to the door over one
 * {@code exec -i}, which is opened when needed and again after it broke. No port is published.
 */
public class DockerRuntime implements ContainerRuntime {

    public record Limits(String memory, String cpus, int processes, String workspaceSize, Duration lifetime) {}

    /** Whether sandboxes have a kernel of their own, and then from which runtime; without one they share the host's. */
    public record Isolation(String runtime) {

        public static Isolation sharedKernel() {
            return new Isolation(null);
        }

        public static Isolation ownKernel(String runtime) {
            if (runtime == null || runtime.isBlank()) {
                throw new IllegalArgumentException("A sandbox with its own kernel needs the name of a runtime");
            }
            return new Isolation(runtime);
        }

        public boolean ownsKernel() {
            return runtime != null;
        }
    }

    /**
     * gVisor counts its threads on the host against the limit of processes, about two for each process in the sandbox,
     * and reaching it ends the sandbox.
     */
    private static final int ISOLATED_TASKS_PER_PROCESS = 4;
    private static final String KERNEL_RELEASE = "/proc/sys/kernel/osrelease";

    private static final Logger LOG = LoggerFactory.getLogger(DockerRuntime.class);
    private static final String BASE_LABEL = "dev.asf.base-commit";
    private static final String NETWORK_LABEL = "dev.asf.egress-network";
    private static final String PORT_LABEL = "dev.asf.application-port";
    /** The network that proxies reach the outside through; sandboxes are never on it. */
    static final String OUTBOUND_NETWORK = "asf-sandbox-egress";
    private static final int PROXY_PORT = 3128;
    private static final int NETWORK_ATTEMPTS = 3;
    private static final Duration MARGIN = Duration.ofSeconds(30);

    private final String cli;
    private final Limits limits;
    private final String proxyImage;
    private final Isolation isolation;
    /** Per sandbox with a proxy: the highest sequence number returned by {@link #egress}. */
    private final Map<String, Long> cursors = new ConcurrentHashMap<>();
    /** Whether a sandbox has a proxy, found once per sandbox. */
    private final Map<String, Boolean> proxied = new ConcurrentHashMap<>();
    /** The open way into the door of a sandbox. */
    private final Map<String, DoorChannel> doors = new ConcurrentHashMap<>();
    /** The port of the application of each sandbox that this process started with a door. */
    private final Map<String, Integer> ports = new ConcurrentHashMap<>();

    public DockerRuntime(String cli, Limits limits, Isolation isolation) {
        this(cli, limits, null, isolation);
    }

    /** {@code proxyImage} is needed only to start sandboxes with an allow-list. */
    public DockerRuntime(String cli, Limits limits, String proxyImage, Isolation isolation) {
        this.isolation = isolation;
        this.cli = cli;
        this.limits = limits;
        this.proxyImage = proxyImage;
        sweepNetworks();
    }

    /** Whether the container tool, and for Docker its daemon, answers. */
    @Override
    public boolean answers() {
        try {
            must(Duration.ofSeconds(5), "version");
            return true;
        } catch (SandboxFailure e) {
            return false;
        }
    }

    @Override
    public void start(String name, String image, String baseCommit, List<String> egress) {
        if (egress.isEmpty()) {
            sandbox(name, image, baseCommit, List.of("--network", "none"), limits.lifetime());
            return;
        }
        onNetwork(name, image, baseCommit, egress, null);
    }

    @Override
    public void startPreview(
            String name, String image, String baseCommit, List<String> egress, Application application) {
        onNetwork(name, image, baseCommit, egress, application);
    }

    /** A sandbox on a network of its own, with a proxy, a door or both. */
    private void onNetwork(
            String name, String image, String baseCommit, List<String> egress, Application application) {
        if (proxyImage == null || proxyImage.isBlank()) {
            throw new SandboxFailure(Reason.UNAVAILABLE, "No image is set for the egress proxy and the door");
        }
        sweepNetworks();
        for (var attempt = 1; ; attempt++) {
            try {
                startWithNetwork(name, image, baseCommit, egress, application);
                return;
            } catch (RuntimeException e) {
                // Another execution process on this machine sweeps a network that has no container yet, which this
                // one has not until its proxy is connected.
                var swept = attempt < NETWORK_ATTEMPTS && networkIsGone(name);
                remove(name);
                if (!swept) {
                    throw e;
                }
                LOG.info("The network of {} was removed while it was being set up; starting again", name);
            }
        }
    }

    private void startWithNetwork(
            String name, String image, String baseCommit, List<String> egress, Application application) {
        var network = name;
        var lifetime = application == null ? limits.lifetime() : application.lifetime();
        var create = new ArrayList<>(List.of("network", "create", "--internal", "--label", NETWORK_LABEL + "=true"));
        create.addAll(withoutHostAddress());
        create.add(network);
        must(MARGIN, create.toArray(String[]::new));
        // Without IPv6 the sandbox has no way to the link-local address of the bridge.
        var options = new ArrayList<String>(List.of(
                "--network", network, "--dns", "127.0.0.1", "--sysctl", "net.ipv6.conf.all.disable_ipv6=1"));
        if (!egress.isEmpty()) {
            var proxy = proxyName(name);
            ensureOutboundNetwork();
            startProxy(proxy, network, egress, lifetime);
            var url = "http://" + address(proxy, network, "egress proxy") + ":" + PROXY_PORT;
            for (var variable : List.of("HTTPS_PROXY", "HTTP_PROXY", "https_proxy", "http_proxy")) {
                options.addAll(List.of("--env", variable + "=" + url));
            }
            // The proxy refuses the sandbox's own servers, as it does every private address.
            options.addAll(List.of(
                    "--env", "NO_PROXY=" + ContainerRuntime.NOT_PROXIED,
                    "--env", "no_proxy=" + ContainerRuntime.NOT_PROXIED));
        }
        if (application != null) {
            options.addAll(List.of("--label", PORT_LABEL + "=" + application.port()));
        }
        sandbox(name, image, baseCommit, options, lifetime);
        if (!egress.isEmpty()) {
            proxied.put(name, true);
            cursors.put(name, 0L);
        }
        if (application != null) {
            startDoor(doorName(name), network, lifetime);
            ports.put(name, application.port());
        }
    }

    private String address(String container, String network, String what) {
        var address = must(
                        MARGIN, "inspect", "--type", "container",
                        "--format", "{{(index .NetworkSettings.Networks \"" + network + "\").IPAddress}}", container)
                .strip();
        if (address.isEmpty()) {
            throw new SandboxFailure(Reason.UNAVAILABLE, "The " + what + " has no address");
        }
        return address;
    }

    /**
     * As hardened as the proxy, on the network of the sandbox alone, and it only sleeps: the program that passes
     * requests is run in it by {@link #request}. The port of the application is kept in a label, so that a process
     * that did not start the sandbox finds it.
     */
    private void startDoor(String door, String network, Duration lifetime) {
        var arguments = new ArrayList<>(List.of(
                "run", "--detach", "--rm", "--init",
                "--name", door,
                "--network", network));
        arguments.addAll(hardened());
        arguments.addAll(List.of("--entrypoint", "sleep", proxyImage, "" + (lifetime.toSeconds() + 60)));
        must(Duration.ofMinutes(10), arguments.toArray(String[]::new));
    }

    /** What the containers beside a sandbox are started with. */
    private static List<String> hardened() {
        return List.of(
                "--cap-drop", "ALL",
                "--security-opt", "no-new-privileges",
                "--user", "10001:10001",
                "--read-only",
                "--tmpfs", "/tmp:rw,nosuid,size=16m",
                "--memory", "96m",
                "--pids-limit", "128");
    }

    @Override
    public ApplicationResponse request(String name, ApplicationRequest request) {
        return door(name).request(request);
    }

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
        var port = ports.get(name);
        String address;
        try {
            if (port == null) {
                port = portLabel(name);
            }
            address = address(name, name, "sandbox");
        } catch (SandboxFailure e) {
            throw lostOr(name, e);
        }
        var opened = DoorChannel.open(List.of(
                cli, "exec", "-i", doorName(name), "java", "-Xmx48m", "-jar", "/app/app.jar", "door",
                address, "" + port));
        doors.put(name, opened);
        return opened;
    }

    private int portLabel(String name) {
        var label = must(
                        MARGIN, "inspect", "--type", "container",
                        "--format", "{{index .Config.Labels \"" + PORT_LABEL + "\"}}", name)
                .strip();
        if (!label.matches("[0-9]{1,5}")) {
            throw new SandboxFailure(Reason.REJECTED, "The sandbox has no application");
        }
        return Integer.parseInt(label);
    }

    /**
     * What makes an internal network one on which the host has no address. Podman puts one there for its resolver,
     * which the adapter does without, and Docker unless its gateway mode says not to, which it can from 28.0 on. The
     * Docker client against the API of Podman gets neither: Podman ignores the option, with a warning.
     */
    private List<String> withoutHostAddress() {
        return must(MARGIN, "network", "create", "--help").contains("--disable-dns")
                ? List.of("--disable-dns")
                : List.of("--opt", "com.docker.network.bridge.gateway_mode_ipv4=isolated");
    }

    private boolean networkIsGone(String name) {
        return must(MARGIN, "network", "ls", "--filter", "name=^" + name + "$", "--format", "{{.Name}}")
                .isBlank();
    }

    private void sandbox(
            String name, String image, String baseCommit, List<String> network, Duration lifetime) {
        var arguments = new ArrayList<>(List.of(
                "run", "--detach", "--rm", "--init",
                "--name", name,
                "--label", BASE_LABEL + "=" + baseCommit));
        arguments.addAll(network);
        var processes = limits.processes();
        if (isolation.ownsKernel()) {
            arguments.addAll(List.of("--runtime", isolation.runtime()));
            processes *= ISOLATED_TASKS_PER_PROCESS;
        }
        arguments.addAll(List.of(
                "--cap-drop", "ALL",
                "--security-opt", "no-new-privileges",
                "--user", "1000:1000",
                "--read-only",
                "--tmpfs", "/workspace:rw,exec,nosuid,mode=1777,size=" + limits.workspaceSize(),
                "--tmpfs", "/tmp:rw,exec,nosuid,mode=1777,size=" + limits.workspaceSize(),
                "--memory", limits.memory(),
                "--cpus", limits.cpus(),
                "--pids-limit", "" + processes,
                "--env", "HOME=/tmp",
                "--entrypoint", "sleep",
                image,
                "" + lifetime.toSeconds()));
        // Generous, because the first start may have to download the image.
        try {
            must(Duration.ofMinutes(10), arguments.toArray(String[]::new));
        } catch (SandboxFailure e) {
            if (!isolation.ownsKernel()) {
                throw e;
            }
            throw new SandboxFailure(Reason.UNAVAILABLE, "Could not start a sandbox with its own kernel (runtime %s): %s"
                    .formatted(isolation.runtime(), e.getMessage()), e);
        }
        if (isolation.ownsKernel()) {
            requireOwnKernel(name);
        }
        try {
            must(MARGIN, "exec", name, "mkdir", WORKSPACE);
        } catch (SandboxFailure e) {
            throw lostOr(name, e);
        }
    }

    /** Removes the sandbox unless it is known not to have the kernel of the host. */
    private void requireOwnKernel(String name) {
        try {
            var own = must(MARGIN, "exec", name, "cat", KERNEL_RELEASE).strip();
            var host = hostKernel();
            if (own.isEmpty() || host.isEmpty()) {
                throw new SandboxFailure(Reason.UNAVAILABLE, "The isolation of the sandbox cannot be checked: the "
                        + (own.isEmpty() ? "sandbox" : "host") + " names no kernel");
            }
            if (own.equals(host)) {
                throw new SandboxFailure(
                        Reason.UNAVAILABLE,
                        "The sandbox has the kernel of the host, so runtime %s does not isolate it"
                                .formatted(isolation.runtime()));
            }
        } catch (SandboxFailure e) {
            var failure = new SandboxFailure(
                    Reason.UNAVAILABLE, "No sandbox with its own kernel: " + e.getMessage(), e);
            try {
                removeContainer(name);
            } catch (SandboxFailure removing) {
                failure.addSuppressed(removing);
            }
            LOG.warn("Refused sandbox {}: {}", name, failure.getMessage());
            throw failure;
        }
    }

    /**
     * The kernel of the machine that the containers run on, which with a virtual machine of the container tool is not
     * that of this process. Docker and Podman name it differently.
     */
    private String hostKernel() {
        var docker = Processes.run(
                command("info", "--format", "{{.KernelVersion}}"), Map.of(), (byte[]) null, MARGIN, 100_000);
        if (docker.exitCode() == 0) {
            return docker.stdout().strip();
        }
        return must(MARGIN, "info", "--format", "{{.Host.Kernel}}").strip();
    }

    /**
     * As hardened as the sandbox, and stops with it. Its first network is the outbound one, so its route out is there.
     * It is connected to the other one before it starts: a runtime with a network stack of its own, such as gVisor,
     * only sees the interfaces that are there at the start.
     */
    private void startProxy(String proxy, String network, List<String> egress, Duration lifetime) {
        var arguments = new ArrayList<>(List.of(
                "create", "--rm", "--init",
                "--name", proxy,
                "--network", OUTBOUND_NETWORK));
        arguments.addAll(hardened());
        arguments.addAll(List.of(
                "--entrypoint", "java",
                proxyImage,
                "-Xmx48m", "-jar", "/app/app.jar", "" + PROXY_PORT, "" + (lifetime.toSeconds() + 60)));
        arguments.addAll(egress);
        must(Duration.ofMinutes(10), arguments.toArray(String[]::new));
        must(MARGIN, "network", "connect", network, proxy);
        must(MARGIN, "start", proxy);
    }

    private void ensureOutboundNetwork() {
        var found = must(MARGIN, "network", "ls", "--filter", "name=^" + OUTBOUND_NETWORK + "$", "--format", "{{.Name}}");
        if (found.isBlank()) {
            var created = Processes.run(command("network", "create", OUTBOUND_NETWORK), Map.of(), (byte[]) null, MARGIN, 100_000);
            // Another start may have created it meanwhile.
            if (created.exitCode() != 0 && !created.stderr().contains("exists")) {
                throw new SandboxFailure(
                        Reason.UNAVAILABLE, "Could not create the outbound network: " + created.stderr().strip());
            }
        }
    }

    private static String doorName(String name) {
        return name + "-door";
    }

    private static String proxyName(String name) {
        return name + "-egress";
    }

    /** Deletes networks of ended sandboxes: the containers remove themselves, but not their network. */
    private void sweepNetworks() {
        try {
            var names = must(MARGIN, "network", "ls", "--filter", "label=" + NETWORK_LABEL, "--format", "{{.Name}}");
            for (var network : names.lines().map(String::strip).filter(n -> !n.isEmpty()).toList()) {
                var users = must(MARGIN, "ps", "--all", "--filter", "network=" + network, "--format", "{{.Names}}");
                if (users.isBlank()) {
                    Processes.run(command("network", "rm", network), Map.of(), (byte[]) null, MARGIN, 100_000);
                }
            }
        } catch (SandboxFailure e) {
            LOG.warn("Could not remove the networks of ended sandboxes: {}", e.getMessage());
        }
    }

    @Override
    public Optional<String> baseCommit(String name) {
        if (!isRunning(name)) {
            return Optional.empty();
        }
        try {
            return Optional.of(must(
                            MARGIN, "inspect", "--type", "container",
                            "--format", "{{index .Config.Labels \"" + BASE_LABEL + "\"}}", name)
                    .strip());
        } catch (SandboxFailure e) {
            // A container removes itself when its lifetime is over, also between these two commands.
            if (!isRunning(name)) {
                return Optional.empty();
            }
            throw e;
        }
    }

    /** "ps" succeeds when nothing matches, which tells a missing container from a broken runtime. */
    private boolean isRunning(String name) {
        return !must(MARGIN, "ps", "--filter", "name=^" + name + "$", "--format", "{{.Names}}")
                .isBlank();
    }

    /** What to report for a command about a sandbox that failed: that it is lost, if it ended meanwhile. */
    private SandboxFailure lostOr(String name, SandboxFailure failure) {
        return isRunning(name)
                ? failure
                : new SandboxFailure(Reason.LOST, "The sandbox no longer exists", failure);
    }

    @Override
    public void upload(String name, Path directory) {
        var pack = new ProcessBuilder("tar", "-C", directory.toString(), "-cf", "-", ".")
                .redirectError(Redirect.DISCARD);
        var unpack = new ProcessBuilder(cli, "exec", "-i", name, "tar", "-C", WORKSPACE, "-xf", "-")
                .redirectOutput(Redirect.DISCARD)
                .redirectError(Redirect.DISCARD);
        List<Process> processes = List.of();
        try {
            processes = ProcessBuilder.startPipeline(List.of(pack, unpack));
            for (var process : processes) {
                if (!process.waitFor(10, TimeUnit.MINUTES) || process.exitValue() != 0) {
                    throw lostOr(name, new SandboxFailure(
                            Reason.UNAVAILABLE, "Could not copy the repository; it may not fit in the workspace"));
                }
            }
        } catch (IOException e) {
            throw new SandboxFailure(Reason.UNAVAILABLE, "Could not copy the repository", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SandboxFailure(Reason.UNAVAILABLE, "Interrupted", e);
        } finally {
            processes.forEach(Process::destroyForcibly);
        }
    }

    @Override
    public ProgramResult run(String name, Program command) {
        var stdin = command.stdin() == null ? null : command.stdin().getBytes(StandardCharsets.UTF_8);
        var output = exec(name, command.arguments(), stdin, command.timeout(), command.maxOutputBytes());
        // 124 is what "timeout" returns; 137 means it had to kill the command.
        var timedOut = output.exitCode() == 124 || output.exitCode() == 137;
        return new ProgramResult(output.exitCode(), output.stdout(), output.stderr(), output.truncated(), timedOut);
    }

    @Override
    public RawResult runRaw(String name, List<String> command, byte[] stdin, Duration timeout, int maxOutputBytes) {
        var output = exec(name, command, stdin, timeout, maxOutputBytes);
        return new RawResult(
                output.exitCode(), output.out().bytes(), output.stderr(), output.out().truncated());
    }

    private Processes.Output exec(String name, List<String> command, byte[] stdin, Duration timeout, int max) {
        var seconds = Math.max(1, timeout.toSeconds());
        var arguments = new ArrayList<>(List.of(
                cli, "exec", "-i", "--workdir", WORKSPACE, name, "timeout", "-k", "5", "" + seconds));
        arguments.addAll(command);
        var output = Processes.run(arguments, Map.of(), stdin, Duration.ofSeconds(seconds).plus(MARGIN), max);
        if (output.exitCode() != 0 && baseCommit(name).isEmpty()) {
            throw new SandboxFailure(Reason.LOST, "The sandbox no longer exists");
        }
        return output;
    }

    @Override
    public synchronized List<EgressRecord> egress(String name) {
        if (!hasProxy(name)) {
            return List.of();
        }
        var cursor = cursors.getOrDefault(name, 0L);
        var records = read(name).stream().filter(r -> r.sequence() > cursor).toList();
        if (!records.isEmpty()) {
            cursors.put(name, records.getLast().sequence());
        }
        return records;
    }

    private boolean hasProxy(String name) {
        return proxied.computeIfAbsent(
                name,
                n -> !must(MARGIN, "ps", "--filter", "name=^" + proxyName(n) + "$", "--format", "{{.Names}}")
                        .isBlank());
    }

    /** All records that the proxy still holds; none if it has already ended. */
    private List<EgressRecord> read(String name) {
        var output = Processes.run(command("logs", proxyName(name)), Map.of(), (byte[]) null, MARGIN, 10_000_000);
        if (output.exitCode() != 0) {
            return List.of();
        }
        return ProxyRecords.parse(output.stdout() + "\n" + output.stderr());
    }

    @Override
    public void remove(String name) {
        var door = doors.remove(name);
        if (door != null) {
            door.close();
        }
        ports.remove(name);
        if (!must(MARGIN, "ps", "--all", "--filter", "name=^" + doorName(name) + "$", "--format", "{{.Names}}")
                .isBlank()) {
            removeContainer(doorName(name));
        }
        var proxy = proxyName(name);
        // All, as a proxy whose sandbox failed to start may never have run, and only a run removes it by itself.
        if (!must(MARGIN, "ps", "--all", "--filter", "name=^" + proxy + "$", "--format", "{{.Names}}").isBlank()) {
            var lost = unreturned(name);
            if (lost > 0) {
                LOG.warn("Removing the egress proxy of {} with {} records that were never returned", name, lost);
            }
            removeContainer(proxy);
        }
        if (baseCommit(name).isPresent()) {
            removeContainer(name);
        }
        var network = must(
                MARGIN, "network", "ls", "--filter", "label=" + NETWORK_LABEL, "--filter", "name=^" + name + "$",
                "--format", "{{.Name}}");
        if (!network.isBlank()) {
            removeNetwork(name);
        }
        cursors.remove(name);
        proxied.remove(name);
    }

    /**
     * Rootless Podman can report an error about the network of a container that it has removed all the same, when
     * it was the last one on its network. What counts is that the container is gone.
     */
    private void removeContainer(String name) {
        var removed = Processes.run(command("rm", "--force", name), Map.of(), (byte[]) null, MARGIN, 100_000);
        if (removed.exitCode() != 0
                && !must(MARGIN, "ps", "--all", "--filter", "name=^" + name + "$", "--format", "{{.Names}}")
                        .isBlank()) {
            throw new SandboxFailure(Reason.UNAVAILABLE, "%s rm failed: %s".formatted(cli, removed.stderr().strip()));
        }
    }

    /** Another process may sweep the network meanwhile, so what counts is that it is gone. */
    private void removeNetwork(String name) {
        var removed = Processes.run(command("network", "rm", name), Map.of(), (byte[]) null, MARGIN, 100_000);
        if (removed.exitCode() != 0 && !networkIsGone(name)) {
            throw new SandboxFailure(
                    Reason.UNAVAILABLE, "%s network rm failed: %s".formatted(cli, removed.stderr().strip()));
        }
    }

    private long unreturned(String name) {
        try {
            var cursor = cursors.getOrDefault(name, 0L);
            return read(name).stream().filter(r -> r.sequence() > cursor).count();
        } catch (SandboxFailure _) {
            return 0;
        }
    }

    private List<String> command(String... arguments) {
        var command = new ArrayList<>(List.of(cli));
        command.addAll(List.of(arguments));
        return command;
    }

    private String must(Duration timeout, String... arguments) {
        var output = Processes.run(command(arguments), Map.of(), (byte[]) null, timeout, 100_000);
        if (output.exitCode() != 0) {
            throw new SandboxFailure(
                    Reason.UNAVAILABLE, "%s %s failed: %s".formatted(cli, arguments[0], output.stderr().strip()));
        }
        return output.stdout();
    }
}
