package dev.asf.quality.core;

import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxPurpose;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.quality.core.domain.model.SearchCriterion;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Searches the head of one repository with {@code asf-scan find}, in a sandbox of the image of the scanners. The
 * document comes from a sandbox that parsed the files of the repository, so it is read strictly: anything that keeps
 * the search from being complete ends in {@code UNKNOWN}, never in a repository without a match.
 */
public class RepositoryFind {

    private static final Duration TIMEOUT = Duration.ofMinutes(10);
    private static final int MAX_OUTPUT = 2_000_000;
    private static final String FORMAT = "asf-find/1";
    private static final JsonMapper JSON =
            JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    private final SandboxApi sandboxes;
    private final SandboxCleanup cleanup;

    public RepositoryFind(SandboxApi sandboxes, SandboxCleanup cleanup) {
        this.sandboxes = sandboxes;
        this.cleanup = cleanup;
    }

    public SearchOutcome find(UUID search, int attempt, String repository, SearchCriterion criterion) {
        SandboxId id = CheckSandboxes.id(search, CheckSandboxes.FIND, attempt);
        CommandResult result;
        try {
            cleanup.beforeCreate(id);
            sandboxes.create(new SandboxSpec(id, repository, null, SandboxPurpose.SCAN));
            result = sandboxes.run(
                    id, new Command(List.of("asf-scan", "find", argument(criterion)), null, TIMEOUT, MAX_OUTPUT));
        } catch (SandboxException e) {
            return SearchOutcome.unknown(
                    "The repository has no sandbox: " + e.getMessage(), e.reason() != Reason.REJECTED);
        } finally {
            cleanup.destroy(id);
        }
        if (result.timedOut()) {
            return SearchOutcome.unknown("The search took longer than 10 minutes", true);
        }
        if (result.truncated()) {
            return SearchOutcome.unknown("The result of the search was cut off", false);
        }
        if (result.exitCode() == 2) {
            return SearchOutcome.unknown(
                    "The scanner image is of an earlier release and cannot search: build it again", false);
        }
        if (result.exitCode() != 0) {
            return SearchOutcome.unknown("The search ended with exit code " + result.exitCode(), true);
        }
        return read(result.stdout(), criterion);
    }

    private static String argument(SearchCriterion criterion) {
        Map<String, Object> fields = new LinkedHashMap<>();
        switch (criterion) {
            case SearchCriterion.Advisory advisory -> {
                fields.put("kind", "advisory");
                fields.put("id", advisory.id());
            }
            case SearchCriterion.Dependency dependency -> {
                fields.put("kind", "dependency");
                fields.put("ecosystem", dependency.ecosystem());
                fields.put("name", dependency.name());
                fields.put("version", dependency.version());
            }
            case SearchCriterion.Text text -> {
                fields.put("kind", "text");
                fields.put("text", text.text());
                fields.put("paths", text.paths());
            }
        }
        return JSON.writeValueAsString(fields);
    }

    private static SearchOutcome read(String output, SearchCriterion criterion) {
        List<SearchOutcome.Match> matches;
        List<String> unread;
        List<String> failed;
        String data;
        boolean more;
        try {
            var root = JSON.readTree(output);
            require(root, "format", "vulnerabilityData", "matches", "more", "unread", "failed");
            if (!FORMAT.equals(root.path("format").asString(""))) {
                return SearchOutcome.unknown(
                        "The scanner image and the control plane do not have the same release", false);
            }
            data = root.path("vulnerabilityData").isNull() ? null : text(root, "vulnerabilityData");
            matches = list(root.path("matches"), node -> {
                require(node, "path", "name", "version");
                return new SearchOutcome.Match(text(node, "path"), text(node, "name"), text(node, "version"));
            });
            unread = list(root.path("unread"), Unreadable::string);
            failed = list(root.path("failed"), node -> {
                require(node, "tool", "reason");
                return text(node, "tool") + " (" + text(node, "reason") + ")";
            });
            if (!root.path("more").isBoolean()) {
                throw new Unreadable();
            }
            more = root.path("more").asBoolean();
        } catch (JacksonException | Unreadable e) {
            return SearchOutcome.unknown("The search wrote a result that cannot be read", false);
        }
        if (!failed.isEmpty()) {
            return SearchOutcome.unknown("The search failed: " + String.join(", ", failed), false);
        }
        if (!matches.isEmpty()) {
            return new SearchOutcome(SearchOutcome.Status.FOUND, matches, more, null, data, false);
        }
        // A text is searched in every file; a dependency is only seen in the build files that can be read.
        if (!(criterion instanceof SearchCriterion.Text) && !unread.isEmpty()) {
            return new SearchOutcome(
                    SearchOutcome.Status.UNKNOWN,
                    List.of(),
                    false,
                    "These build files cannot be read: " + String.join(", ", unread),
                    data,
                    false);
        }
        return new SearchOutcome(SearchOutcome.Status.NOT_FOUND, List.of(), false, null, data, false);
    }

    private static final class Unreadable extends RuntimeException {

        static String string(JsonNode node) {
            if (!node.isString()) {
                throw new Unreadable();
            }
            return node.asString();
        }
    }

    private static void require(JsonNode node, String... fields) {
        if (node == null || !node.isObject() || !Set.copyOf(node.propertyNames()).equals(Set.of(fields))) {
            throw new Unreadable();
        }
    }

    private static String text(JsonNode node, String field) {
        return Unreadable.string(node.path(field));
    }

    private static <T> List<T> list(JsonNode node, Function<JsonNode, T> entry) {
        if (!node.isArray()) {
            throw new Unreadable();
        }
        var list = new ArrayList<T>();
        node.forEach(value -> list.add(entry.apply(value)));
        return list;
    }
}
