package dev.asf.execution.adapter.docker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.execution.adapter.docker.DockerRuntime.Limits;
import dev.asf.execution.adapter.process.PreviewContract;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Applications in sandboxes on real containers of the tool that ASF_CONTAINER_CLI names, with the image of the door
 * built from the jar of this build.
 */
class SandboxPreviewIT extends PreviewContract {

    private static final String CLI = SandboxEgressIT.cli();

    private static final DockerRuntime RUNTIME = new DockerRuntime(
            CLI,
            new Limits("256m", "2", 200, "64m", Duration.ofMinutes(10)),
            SandboxEgressIT.PROXY_IMAGE,
            SandboxEgressIT.isolation());

    @Override
    protected ContainerRuntime runtime() {
        return RUNTIME;
    }

    @Override
    protected String image() {
        return SandboxEgressIT.IMAGE;
    }

    @Override
    protected String doorImage() {
        return SandboxEgressIT.PROXY_IMAGE;
    }

    @Override
    protected void prepare() throws Exception {
        SandboxEgressIT.buildProxyImage();
    }

    @Override
    protected void killDoor(SandboxKey id) throws Exception {
        run("exec", id + "-door", "sh", "-c",
                "for p in /proc/[0-9]*; do grep -qa 'app[.]jar.door' \"$p/cmdline\" && kill \"${p#/proc/}\"; done; true");
    }

    @Override
    protected List<String> unreachable(SandboxKey id, SandboxKey other) throws Exception {
        var subnet = run("network", "inspect", "--format",
                CLI.equals("podman") ? "{{(index .Subnets 0).Subnet}}" : "{{(index .IPAM.Config 0).Subnet}}",
                id.toString());
        var gateway = subnet.replaceAll("\\.0/\\d+$", ".1");
        var neighbour = run("inspect", "--type", "container", "--format",
                "{{(index .NetworkSettings.Networks \"" + other + "\").IPAddress}}", other.toString());
        var addresses = new ArrayList<>(List.of("1.1.1.1:443", "169.254.169.254:80", neighbour + ":" + PORT));
        for (var port : new int[] {22, 53, 80, 443}) {
            addresses.add(gateway + ":" + port);
        }
        return addresses;
    }

    @Override
    protected void assertNothingPublished(SandboxKey id) throws Exception {
        for (var container : List.of(id.toString(), id + "-door")) {
            assertEquals("", run("port", container));
        }
    }

    @Override
    protected void assertNothingLeftOf(SandboxKey id) throws Exception {
        assertEquals("", run("ps", "--all", "--filter", "name=" + id, "--format", "{{.Names}}"));
        assertTrue(!run("network", "ls", "--format", "{{.Name}}").contains(id.toString()));
    }

    @Test
    void theDoorAndTheProxyLiveAsLongAsTheSandbox() throws Exception {
        var id = create(LISTED);

        var expected = "" + (LIFETIME.toSeconds() + 60);
        assertTrue(command(id + "-door").endsWith(expected + "]"), command(id + "-door"));
        assertTrue(command(id + "-egress").contains(" " + expected + " "), command(id + "-egress"));
        assertTrue(command(id.toString()).endsWith(LIFETIME.toSeconds() + "]"), command(id.toString()));
    }

    private static String command(String container) throws Exception {
        return run("inspect", "--type", "container", "--format", "{{.Config.Cmd}}", container);
    }

    private static String run(String... arguments) throws Exception {
        var command = new ArrayList<>(List.of(CLI));
        command.addAll(List.of(arguments));
        return host(repository, command.toArray(String[]::new)).strip();
    }

    private static String host(java.nio.file.Path directory, String... command) throws Exception {
        var process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        var output = new String(process.getInputStream().readAllBytes());
        if (process.waitFor() != 0) {
            throw new java.io.IOException(String.join(" ", command) + " failed: " + output);
        }
        return output;
    }
}
