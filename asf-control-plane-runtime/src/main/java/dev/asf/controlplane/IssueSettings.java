package dev.asf.controlplane;

import dev.asf.issuetracking.core.domain.model.TrackedRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** The repositories whose issues can start work: those with {@code issues}. A mistake stops the start. */
record IssueSettings(List<TrackedRepository> repositories) {

    static final int DEFAULT_MAX_OPEN = 5;

    static IssueSettings read(Map<String, Map<String, String>> repositories, String publicUrl, String portalDir) {
        var tracked = new ArrayList<TrackedRepository>();
        var seen = new HashMap<String, String>();
        new TreeMap<>(repositories).forEach((name, settings) -> {
            var issues = new TreeMap<String, String>();
            settings.forEach((key, value) -> {
                if (key.equals("issues") || key.startsWith("issues.")) {
                    issues.put(key.substring(Math.min(key.length(), "issues.".length())), value);
                }
            });
            if (issues.isEmpty()) {
                return;
            }
            var where = "Repository '" + name + "': asf.sandbox.repositories." + name + ".issues";
            for (var key : issues.keySet()) {
                if (!key.equals("label") && !key.equals("max-open")) {
                    throw new IllegalStateException(where + " has the keys label and max-open, not '" + key + "'.");
                }
            }
            var github = settings.get("github");
            if (github == null) {
                throw new IllegalStateException(where + " needs github, as the issues are those on GitHub.");
            }
            var label = issues.getOrDefault("label", "").strip();
            if (label.isEmpty() || label.length() > 50) {
                throw new IllegalStateException(where + ".label must name the label that starts work.");
            }
            var maxOpen = DEFAULT_MAX_OPEN;
            var configured = issues.get("max-open");
            if (configured != null) {
                try {
                    maxOpen = Integer.parseInt(configured.strip());
                } catch (NumberFormatException e) {
                    throw new IllegalStateException(where + ".max-open must be a number, not '" + configured + "'.", e);
                }
                if (maxOpen < 1) {
                    throw new IllegalStateException(where + ".max-open must be at least 1, not " + maxOpen + ".");
                }
            }
            if (publicUrl == null || publicUrl.isBlank() || portalDir == null || portalDir.isBlank()) {
                throw new IllegalStateException(where + " needs ASF_PUBLIC_URL (asf.public-url) and ASF_PORTAL_DIR "
                        + "(asf.portal.dir), as comments in issues lead to the portal.");
            }
            var other = seen.put((github + "#" + label).toLowerCase(Locale.ROOT), name);
            if (other != null) {
                throw new IllegalStateException("Repositories '" + other + "' and '" + name
                        + "' have the same github and issues.label: one label can start work for one of them only.");
            }
            tracked.add(new TrackedRepository(name, github, label, maxOpen));
        });
        return new IssueSettings(List.copyOf(tracked));
    }
}
