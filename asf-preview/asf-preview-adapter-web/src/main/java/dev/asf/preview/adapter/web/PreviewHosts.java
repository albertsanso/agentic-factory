package dev.asf.preview.adapter.web;

import dev.asf.platform.kernel.WorkItemId;
import java.net.URI;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/** Which work item a host names, under a pattern such as {@code https://*.preview.example.net}. */
public record PreviewHosts(String scheme, String suffix) {

    private static final Pattern LABEL = Pattern.compile(
            "p-([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})");

    public static PreviewHosts of(String pattern) {
        var address = URI.create(pattern.replace("*", "p"));
        // The host without the label that stands for the work item.
        return new PreviewHosts(address.getScheme(), address.getHost().substring(1).toLowerCase(Locale.ROOT));
    }

    public boolean secure() {
        return scheme.equals("https");
    }

    /** {@code host} without a port. */
    public Optional<WorkItemId> workItem(String host) {
        var name = host == null ? "" : host.toLowerCase(Locale.ROOT);
        if (!name.endsWith(suffix)) {
            return Optional.empty();
        }
        var label = LABEL.matcher(name.substring(0, name.length() - suffix.length()));
        return label.matches()
                ? Optional.of(new WorkItemId(UUID.fromString(label.group(1))))
                : Optional.empty();
    }
}
