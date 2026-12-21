package dev.asf.execution.core.domain.model;

import java.util.List;
import java.util.regex.Pattern;

/**
 * {@code image} must contain Git, a POSIX shell, tar, and whatever the repository needs to build; without
 * {@code egress} it has no network, so it must hold all dependencies. {@code egress} lists the hosts, as
 * {@code host} or {@code host:port}, that its sandboxes may reach through the proxy.
 */
public record Repository(String url, String image, List<String> egress) {

    private static final Pattern HOST = Pattern.compile(
            "[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)*");

    public Repository {
        egress = egress == null ? List.of() : List.copyOf(egress);
        egress.forEach(Repository::validate);
    }

    public Repository(String url, String image) {
        this(url, image, List.of());
    }

    private static void validate(String destination) {
        if (destination == null || destination.isBlank()) {
            throw new IllegalArgumentException("An egress host must not be empty");
        }
        var value = destination.strip();
        if (value.contains("://") || value.contains("/") || value.contains("*")) {
            throw new IllegalArgumentException(
                    "Egress '%s' must be a host name or host:port, without scheme, path or wildcard".formatted(destination));
        }
        var colon = value.lastIndexOf(':');
        var host = colon < 0 ? value : value.substring(0, colon);
        if (colon >= 0) {
            try {
                var port = Integer.parseInt(value.substring(colon + 1));
                if (port < 1 || port > 65535) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Egress '%s' has a port outside 1-65535".formatted(destination));
            }
        }
        if (!HOST.matcher(host.toLowerCase(java.util.Locale.ROOT)).matches()) {
            throw new IllegalArgumentException("Egress '%s' does not start with a host name".formatted(destination));
        }
    }
}
