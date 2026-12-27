package dev.asf.execution.adapter.kubernetes;

import dev.asf.execution.adapter.process.Processes;
import dev.asf.execution.core.SandboxFailure;
import dev.asf.execution.core.SandboxFailure.Reason;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The command line of the cluster, always with the kubeconfig of this process and in the namespace of sandboxes. */
final class Kubectl {

    private static final int MAX_ANSWER = 10_000_000;

    private final ClusterSettings settings;
    private final JsonMapper json = JsonMapper.builder().build();

    Kubectl(ClusterSettings settings) {
        this.settings = settings;
    }

    List<String> command(String... arguments) {
        var command = new ArrayList<>(List.of(
                settings.kubectl(),
                "--kubeconfig=" + settings.kubeconfig(),
                "--namespace=" + settings.namespace()));
        command.addAll(List.of(arguments));
        return command;
    }

    Processes.Output run(byte[] stdin, Duration timeout, String... arguments) {
        return Processes.run(command(arguments), Map.of(), stdin, timeout, MAX_ANSWER);
    }

    /** The standard output of a command that must succeed. */
    String must(Duration timeout, String... arguments) {
        return succeeded(run(null, timeout, arguments), arguments[0]);
    }

    /** Creates what {@code manifest} describes and returns it as the cluster has it. */
    JsonNode create(Object manifest, Duration timeout) {
        var input = json.writeValueAsString(manifest).getBytes(StandardCharsets.UTF_8);
        return parse(succeeded(run(input, timeout, "create", "--filename=-", "--output=json"), "create"));
    }

    /** Creates everything that {@code manifest} describes, for which there is no single answer. */
    void createAll(Object manifest, Duration timeout) {
        var input = json.writeValueAsString(manifest).getBytes(StandardCharsets.UTF_8);
        succeeded(run(input, timeout, "create", "--filename=-"), "create");
    }

    /** The answer of a command that prints JSON; missing if it printed nothing. */
    JsonNode get(Duration timeout, String... arguments) {
        var all = new ArrayList<>(List.of(arguments));
        all.add("--output=json");
        return parse(must(timeout, all.toArray(String[]::new)));
    }

    private JsonNode parse(String text) {
        if (text.isBlank()) {
            return json.missingNode();
        }
        try {
            return json.readTree(text);
        } catch (JacksonException e) {
            throw new SandboxFailure(Reason.UNAVAILABLE, "The cluster did not answer with JSON", e);
        }
    }

    private static String succeeded(Processes.Output output, String verb) {
        if (output.exitCode() != 0) {
            throw new SandboxFailure(
                    Reason.UNAVAILABLE, "kubectl %s failed: %s".formatted(verb, output.stderr().strip()));
        }
        if (output.truncated()) {
            throw new SandboxFailure(Reason.UNAVAILABLE, "kubectl %s answered with too much".formatted(verb));
        }
        return output.stdout();
    }
}
