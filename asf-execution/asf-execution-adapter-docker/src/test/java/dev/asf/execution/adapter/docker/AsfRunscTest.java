package dev.asf.execution.adapter.docker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@code deploy/asf-runsc}, which applies the limits of a sandbox where gVisor cannot, with stand-ins for runsc and
 * systemd-run that write down how they were called.
 */
class AsfRunscTest {

    private static final Path SCRIPT = Path.of("../../deploy/asf-runsc").toAbsolutePath().normalize();

    @TempDir
    Path directory;

    private Path calls;

    @BeforeEach
    void standIns() throws Exception {
        assumeTrue(Stream.of(System.getenv("PATH").split(":"))
                .anyMatch(folder -> Files.isExecutable(Path.of(folder, "jq"))), "jq is not installed");
        calls = directory.resolve("calls");
        for (var program : List.of("runsc", "systemd-run")) {
            var file = Files.writeString(
                    directory.resolve(program), "#!/bin/sh\necho \"" + program + " $*\" >> " + calls + "\n");
            assertTrue(file.toFile().setExecutable(true));
        }
    }

    @Test
    void createsTheSandboxInAScopeWithTheLimitsOfTheBundle() throws Exception {
        bundle("""
                {"linux": {"resources": {"memory": {"limit": 268435456, "swap": 536870912},
                  "pids": {"limit": 400}, "cpu": {"quota": 200000, "period": 100000}}}}""");

        assertEquals(0, run("--systemd-cgroup", "create", "--bundle", directory.toString(), "id"));

        assertEquals(
                "systemd-run --user --scope --quiet --collect -p MemoryMax=268435456 -p MemorySwapMax=268435456 "
                        + "-p TasksMax=400 -p CPUQuota=200% -- " + directory.resolve("runsc")
                        + " --ignore-cgroups --systemd-cgroup create --bundle " + directory + " id\n",
                Files.readString(calls));
    }

    @Test
    void passesOtherCommandsOnWithoutAScope() throws Exception {
        assertEquals(0, run("exec", "--process", "p.json", "id"));

        assertEquals("runsc --ignore-cgroups exec --process p.json id\n", Files.readString(calls));
    }

    @Test
    void startsNothingWhenItCannotSetTheLimits() throws Exception {
        var create = new String[] {"create", "--bundle", directory.toString(), "id"};

        assertNotEquals(0, run(create), "no bundle");
        bundle("not JSON");
        assertNotEquals(0, run(create), "unreadable bundle");
        bundle("""
                {"linux": {"resources": {"memory": {"limit": "1 -p Delegate=yes"}}}}""");
        assertNotEquals(0, run(create), "a limit that is no number");
        assertNotEquals(0, run("run", "--bundle", directory.toString(), "id"), "another way to start one");
        bundle("{}");
        assertNotEquals(0, run(Map.of("_CONTAINERS_ROOTLESS_UID", ""), create), "not rootless");

        assertFalse(Files.exists(calls), "nothing was started");
    }

    private void bundle(String config) throws IOException {
        Files.writeString(directory.resolve("config.json"), config);
    }

    private int run(String... arguments) throws Exception {
        return run(Map.of("_CONTAINERS_ROOTLESS_UID", "1000"), arguments);
    }

    private int run(Map<String, String> environment, String... arguments) throws Exception {
        var command = new ArrayList<>(List.of("sh", SCRIPT.toString()));
        command.addAll(List.of(arguments));
        var builder = new ProcessBuilder(command).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD);
        builder.environment().putAll(environment);
        builder.environment().put("ASF_RUNSC", directory.resolve("runsc").toString());
        builder.environment().put("PATH", directory + ":" + System.getenv("PATH"));
        return builder.start().waitFor();
    }
}
