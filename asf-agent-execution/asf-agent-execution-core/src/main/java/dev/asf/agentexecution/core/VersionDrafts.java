package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.AgentDefinitionCheck.Problem;
import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.PublishedVersion;
import dev.asf.agentexecution.core.domain.port.PublishedVersions;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Makes the version that a person asks for out of a published one, and says what stands against it. The rules are those
 * for folders; what a person cannot change is taken from the version that it is based on.
 */
public class VersionDrafts {

    public static final int MAX_PROMPT = 100_000;

    private final PublishedVersions versions;
    private final AgentDefinitionCheck check;
    private final PublicationRule rule;

    public VersionDrafts(PublishedVersions versions, AgentDefinitionCheck check, PublicationRule rule) {
        this.versions = versions;
        this.check = check;
        this.rule = rule;
    }

    /**
     * {@code version} is null if there are problems. {@code additionalTools} need a second person. {@code same} is a
     * published version that is equal in everything but its number, or null.
     */
    public record Draft(
            AgentVersionNumber base,
            AgentVersionNumber number,
            AgentVersion version,
            List<String> changed,
            List<String> additionalTools,
            AgentVersionNumber same,
            List<Problem> problems) {}

    /** Empty if the role has no version {@code base}. */
    public Optional<Draft> draft(String role, String base, VersionChanges changes) {
        AgentVersionNumber number;
        try {
            number = AgentVersionNumber.parse(base);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        var ofRole = versions.ofRole(role);
        return ofRole.stream()
                .map(PublishedVersion::version)
                .filter(version -> version.number().equals(number))
                .findFirst()
                .map(found -> draft(found, changes, ofRole));
    }

    private Draft draft(AgentVersion base, VersionChanges changes, List<PublishedVersion> ofRole) {
        var number = base.number()
                .nextOfPortal(ofRole.stream().map(published -> published.version().number()).toList());
        var changed = changes.changed(base);
        var prompt = changes.prompt() == null ? base.prompt() : changes.prompt();
        var settings = settings(base, changes);
        var result = check.check(new DeclaredAgent(
                base.role() + "@" + number, base.role(), number.toString(), settings, prompt, hash(settings, prompt)));
        var problems = new ArrayList<>(result.problems());
        if (prompt.length() > MAX_PROMPT) {
            problems.add(new Problem(
                    "prompt",
                    "The prompt has %d characters, and at most %d are allowed".formatted(prompt.length(), MAX_PROMPT)));
        }
        if (result.version() != null) {
            rule.unknownType(result.version()).ifPresent(problem -> problems.add(new Problem(null, problem)));
            rule.disagreement(result.version()).ifPresent(problem -> problems.add(new Problem(null, problem)));
        }
        if (!problems.isEmpty()) {
            return new Draft(base.number(), number, null, changed, List.of(), null, List.copyOf(problems));
        }
        var version = result.version();
        var same = ofRole.stream()
                .map(PublishedVersion::version)
                .filter(published -> equal(published, version))
                .map(AgentVersion::number)
                // If several are, the one that the person started from says the most.
                .min(java.util.Comparator.comparing(published -> !published.equals(base.number())))
                .orElse(null);
        return new Draft(
                base.number(), number, version, changed,
                ToolScope.additional(version.tools(), base.number(), ofRole), same, List.of());
    }

    /** As the settings file of a folder would hold them. */
    private static Map<String, Object> settings(AgentVersion base, VersionChanges changes) {
        var settings = new LinkedHashMap<String, Object>();
        settings.put("model", changes.model() == null ? base.model() : changes.model());
        settings.put("effort", changes.effort() == null ? base.effort() : changes.effort());
        settings.put(
                "tools", new ArrayList<>(new LinkedHashSet<>(changes.tools() == null ? base.tools() : changes.tools())));
        settings.put("limits", Map.of("calls", changes.calls() == null ? base.callLimit() : changes.calls()));
        settings.put("rules", base.rules().stream()
                .map(denied -> Map.of("tool", denied.tool(), "argument", denied.argument(), "deny", denied.deny()))
                .toList());
        settings.put(
                "produces", Map.of("type", base.produces().type(), "version", base.produces().version()));
        settings.put("changes", base.changes().name().toLowerCase(Locale.ROOT));
        var context = changes.contextTokens() == null ? base.contextTokens() : changes.contextTokens();
        if (context != 0) {
            settings.put("context", Map.of("tokens", context));
        }
        return settings;
    }

    private static boolean equal(AgentVersion one, AgentVersion other) {
        return one.model().equals(other.model())
                && one.effort().equals(other.effort())
                && one.prompt().equals(other.prompt())
                && Set.copyOf(one.tools()).equals(Set.copyOf(other.tools()))
                && one.callLimit() == other.callLimit()
                && one.rules().equals(other.rules())
                && one.produces().equals(other.produces())
                && one.changes() == other.changes()
                && one.contextTokens() == other.contextTokens();
    }

    /** No file stands behind such a version, so this only has to differ from the hash of any folder. */
    private static String hash(Map<String, Object> settings, String prompt) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (var content : List.of("portal", String.valueOf(settings), prompt)) {
                var bytes = content.getBytes(StandardCharsets.UTF_8);
                digest.update((bytes.length + ":").getBytes(StandardCharsets.UTF_8));
                digest.update(bytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
