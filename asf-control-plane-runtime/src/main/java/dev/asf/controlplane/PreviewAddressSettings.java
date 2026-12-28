package dev.asf.controlplane;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.preview.core.domain.port.PreviewAddresses;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * Where previews are reached: {@code ASF_PREVIEW_URL} is a pattern whose {@code *} stands for the work item, so that
 * each work item has an origin of its own, apart from that of the portal. Without one, a factory that is used on one
 * machine has a default, and any other has no previews.
 */
record PreviewAddressSettings(Optional<String> pattern, int port, Optional<String> warning)
        implements PreviewAddresses {

    @Override
    public Optional<String> of(WorkItemId workItemId) {
        return pattern.map(found -> found.replace("*", "p-" + workItemId));
    }

    static PreviewAddressSettings read(String url, int port, String publicUrl) {
        if (port < 1 || port > 65535) {
            throw new IllegalStateException("asf.preview.port (ASF_PREVIEW_PORT) must be a port, from 1 to 65535.");
        }
        var portal = publicUrl == null || publicUrl.isBlank() ? null : host(publicUrl.strip(), "ASF_PUBLIC_URL");
        if (url == null || url.isBlank()) {
            var local = portal == null || onThisMachine(portal);
            return new PreviewAddressSettings(
                    local ? Optional.of("http://*.preview.localhost:" + port) : Optional.empty(), port,
                    Optional.empty());
        }
        var pattern = url.strip().replaceAll("/+$", "");
        if (!pattern.matches("https?://\\*\\.[^/*?#@]+")) {
            throw new IllegalStateException("asf.preview.url (ASF_PREVIEW_URL) must be a pattern such as "
                    + "https://*.preview.example.net, without a path, but is " + pattern);
        }
        var previews = host(pattern.replace("*", "p"), "ASF_PREVIEW_URL").substring(2);
        return new PreviewAddressSettings(Optional.of(pattern), port, apart(previews, portal));
    }

    /**
     * A script can set a cookie for a domain above its own, so previews must not be under the portal's, nor the portal
     * under theirs. Names under {@code localhost} are apart from it in browsers.
     */
    private static Optional<String> apart(String previews, String portal) {
        if (portal == null || portal.equals("localhost") && previews.endsWith(".localhost")) {
            return Optional.empty();
        }
        if (previews.equals(portal) || previews.endsWith("." + portal) || portal.endsWith("." + previews)) {
            throw new IllegalStateException(("asf.preview.url (ASF_PREVIEW_URL) has the host %s and "
                            + "asf.public-url (ASF_PUBLIC_URL) the host %s: previews need a domain apart from the portal's")
                    .formatted(previews, portal));
        }
        var first = Arrays.asList(previews.split("\\."));
        var second = Arrays.asList(portal.split("\\."));
        var shared = 0;
        while (shared < Math.min(first.size(), second.size())
                && first.get(first.size() - 1 - shared).equals(second.get(second.size() - 1 - shared))) {
            shared++;
        }
        return shared > 1
                ? Optional.of(("Previews at %s share a domain with the portal at %s. Unless that is a domain under "
                                + "which others register their own, give previews one apart.")
                        .formatted(previews, portal))
                : Optional.empty();
    }

    private static boolean onThisMachine(String host) {
        return host.equals("localhost") || host.endsWith(".localhost") || host.equals("127.0.0.1")
                || host.equals("[::1]");
    }

    private static String host(String url, String setting) {
        try {
            var host = new URI(url).getHost();
            if (host == null) {
                throw new IllegalStateException(setting + " has no host that can be read: " + url);
            }
            return host.toLowerCase(Locale.ROOT);
        } catch (URISyntaxException e) {
            throw new IllegalStateException(setting + " is no URL: " + url, e);
        }
    }
}
