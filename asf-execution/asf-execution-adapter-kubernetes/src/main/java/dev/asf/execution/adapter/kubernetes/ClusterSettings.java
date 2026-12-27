package dev.asf.execution.adapter.kubernetes;

import java.nio.file.Path;
import java.time.Duration;
import java.util.regex.Pattern;

/**
 * How sandboxes run on a cluster. Memory and the size of the workspace are written as the container tools take them
 * ({@code 512m}, {@code 4g}), as they are the same settings on both platforms.
 *
 * @param proxyImage needed only to start sandboxes with a list of hosts
 */
public record ClusterSettings(
        String kubectl,
        Path kubeconfig,
        String namespace,
        String runtimeClass,
        String egressRuntimeClass,
        String cpuRequest,
        Duration startTimeout,
        String memory,
        String cpus,
        String workspaceSize,
        Duration lifetime,
        String proxyImage) {

    private static final Pattern SIZE = Pattern.compile("(\\d+)([bkmg]?)", Pattern.CASE_INSENSITIVE);

    /** A size of a container tool as a quantity of Kubernetes, whose {@code m} would be a thousandth. */
    static String quantity(String size) {
        var match = SIZE.matcher(size.strip());
        if (!match.matches()) {
            throw new IllegalArgumentException("Not a size: " + size);
        }
        return match.group(1) + switch (match.group(2).toLowerCase(java.util.Locale.ROOT)) {
            case "k" -> "Ki";
            case "m" -> "Mi";
            case "g" -> "Gi";
            default -> "";
        };
    }
}
