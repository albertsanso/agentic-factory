package dev.asf.execution.adapter.kubernetes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.execution.core.SandboxFailure;
import dev.asf.execution.core.SandboxFailure.Reason;
import dev.asf.execution.core.domain.model.Program;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The adapter against a program that answers as kubectl could, without a cluster. */
class KubectlStandInTest {

    private static final String RUNNING = """
            {"metadata":{"annotations":{"asf.dev/base-commit":"abc"}},"status":{"phase":"Running"}}""";

    @TempDir
    Path directory;

    private Path pod;
    private Path pods;
    private Path calls;
    private Path exec;

    @BeforeEach
    void files() throws IOException {
        pod = directory.resolve("pod.json");
        pods = directory.resolve("pods.json");
        calls = directory.resolve("calls");
        exec = directory.resolve("exec.sh");
        Files.writeString(pod, RUNNING);
        Files.writeString(pods, "{\"items\":[]}");
    }

    /** Answers "get pod" and "get pods" from files, records every call, and runs exec.sh for a command. */
    private KubernetesRuntime runtime() throws IOException {
        var kubectl = directory.resolve("kubectl");
        Files.writeString(kubectl, """
                #!/bin/sh
                shift 2
                echo "$*" >> '%1$s/calls'
                case "$1 $2" in
                    "exec "*) exec '%1$s/exec.sh' "$@" ;;
                    "get pod") cat '%1$s/pod.json' ;;
                    "get pods") cat '%1$s/pods.json' ;;
                    *) exit 0 ;;
                esac
                """.formatted(directory));
        assertTrue(kubectl.toFile().setExecutable(true));
        return new KubernetesRuntime(new ClusterSettings(
                kubectl.toString(), Path.of("kubeconfig"), "asf-sandboxes", "a", "b", "500m", Duration.ofSeconds(5),
                "256m", "1", "64m", Duration.ofMinutes(1), null));
    }

    private void commands(String script) throws IOException {
        Files.writeString(exec, "#!/bin/sh\n" + script + "\n");
        assertTrue(exec.toFile().setExecutable(true));
    }

    private static final Program ECHO = new Program(List.of("echo", "hi"), null, Duration.ofSeconds(10), 1000);

    /** The marker is the sixth argument after "--". */
    private static final String MARKER =
            "while [ \"$1\" != -- ]; do [ $# -gt 0 ] || exit 0; shift; done; marker=$6";

    @Test
    void takesTheExitCodeFromTheMarkerAndEndsTheShellThatWaits() throws IOException {
        commands("case \"$*\" in *kill*) exit 0 ;; esac\n" + MARKER
                + "; printf 'out\\n%s 3 42\\n' \"$marker\"; printf 'err\\n%s\\n' \"$marker\" >&2; sleep 30");

        var result = runtime().run("asf-1", ECHO);

        assertEquals(3, result.exitCode());
        assertEquals("out", result.stdout());
        assertEquals("err", result.stderr());
        assertTrue(Files.readString(calls).contains("kill \"$1\" 2>/dev/null; true sh 42"), Files.readString(calls));
    }

    @Test
    void anOutputThatWasCutOffIsNoResultEvenWithExitCodeZero() throws IOException {
        commands("printf 'half of the out'; exit 0");

        var failure = assertThrows(SandboxFailure.class, () -> runtime().run("asf-1", ECHO));

        assertEquals(Reason.UNAVAILABLE, failure.reason(), failure.getMessage());
    }

    @Test
    void anErrorOfKubectlIsNotTheExitCodeOfTheCommand() throws IOException {
        commands("echo 'error: unable to upgrade connection' >&2; exit 1");

        var failure = assertThrows(SandboxFailure.class, () -> runtime().run("asf-1", ECHO));

        assertEquals(Reason.UNAVAILABLE, failure.reason());
        assertTrue(failure.getMessage().contains("unable to upgrade connection"), failure.getMessage());
    }

    @Test
    void aCommandOfASandboxThatIsGoneIsLost() throws IOException {
        commands("exit 1");
        var runtime = runtime();
        Files.writeString(pod, "");

        assertEquals(Reason.LOST, assertThrows(SandboxFailure.class, () -> runtime.run("asf-1", ECHO)).reason());
    }

    /** The status of a pod says a moment later than its node that the container ended. */
    @Test
    void aCommandThatMeetsAContainerThatJustEndedIsLost() throws IOException {
        commands("(sleep 1; : > '" + pod + "') > /dev/null 2>&1 & "
                + "echo 'error: failed to exec in container: task not found' >&2; exit 1");

        var failure = assertThrows(SandboxFailure.class, () -> runtime().run("asf-1", ECHO));

        assertEquals(Reason.LOST, failure.reason(), failure.getMessage());
    }

    @Test
    void aCommandWhoseSandboxDiedUnderItIsLost() throws IOException {
        commands("(sleep 1; : > '" + pod + "') > /dev/null 2>&1 & "
                + "echo 'waiting on PID 29: urpc method \"containerManager.WaitPID\" failed: EOF' >&2; exit 128");

        var failure = assertThrows(SandboxFailure.class, () -> runtime().run("asf-1", ECHO));

        assertEquals(Reason.LOST, failure.reason(), failure.getMessage());
    }

    @Test
    void aPodThatIsBeingDeletedOrHasEndedIsGone() throws IOException {
        var runtime = runtime();
        assertEquals("abc", runtime.baseCommit("asf-1").orElseThrow());

        Files.writeString(pod, RUNNING.replace("\"metadata\":{", "\"metadata\":{\"deletionTimestamp\":\"2026-01-01T00:00:00Z\","));
        assertTrue(runtime.baseCommit("asf-1").isEmpty());

        Files.writeString(pod, RUNNING.replace("Running", "Succeeded"));
        assertTrue(runtime.baseCommit("asf-1").isEmpty());
    }

    @Test
    void removesOnlySandboxesOfWhichAllEndedMoreThanAnHourAgo() throws IOException {
        var old = Instant.now().minus(Duration.ofHours(2)).toString();
        var fresh = Instant.now().minus(Duration.ofMinutes(5)).toString();
        Files.writeString(pods, "{\"items\":[" + String.join(",",
                ended("old", old), ended("fresh", fresh), ended("half", old), running("half"), running("busy"),
                "{\"metadata\":{\"labels\":{\"asf.dev/sandbox-name\":\"evicted\"}},\"status\":{\"phase\":\"Failed\",\"startTime\":\""
                        + old + "\"}}") + "]}");
        Files.writeString(pod, "");

        runtime();

        var log = Files.readString(calls);
        assertTrue(log.contains("get pods --selector=asf.dev/sandbox-name --output=json"), log);
        assertTrue(log.contains("delete pods,networkpolicies --selector=asf.dev/sandbox-name=old "), log);
        assertTrue(log.contains("delete pods,networkpolicies --selector=asf.dev/sandbox-name=evicted "), log);
        for (var kept : List.of("fresh", "half", "busy")) {
            assertFalse(log.contains("sandbox-name=" + kept), log);
        }
    }

    private static String ended(String sandbox, String at) {
        return """
                {"metadata":{"labels":{"asf.dev/sandbox-name":"%s"}},"status":{"phase":"Succeeded",
                "containerStatuses":[{"state":{"terminated":{"finishedAt":"%s"}}}]}}""".formatted(sandbox, at);
    }

    private static String running(String sandbox) {
        return "{\"metadata\":{\"labels\":{\"asf.dev/sandbox-name\":\"%s\"}},\"status\":{\"phase\":\"Running\"}}"
                .formatted(sandbox);
    }
}
