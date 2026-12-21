package dev.asf.quality.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The document that {@code asf-scan} writes, read strictly: it comes from a sandbox that parsed the files of the change,
 * so anything that has not its form, is missing or is new makes it unreadable, and never an empty result.
 */
record ScanDocument(
        String vulnerabilityData,
        List<Failure> failed,
        List<Secret> secrets,
        List<Code> code,
        List<Vulnerability> vulnerabilities,
        List<Dependency> base,
        List<Dependency> change,
        List<String> unread,
        List<String> unparsed) {

    record Failure(String tool, String reason) {}

    record Secret(String rule, String path, int line) {}

    record Code(String rule, String severity, String category, String weakness, String path, int line) {}

    record Vulnerability(String path, String ecosystem, String name, String version, String id, String severity) {}

    record Dependency(String path, String ecosystem, String name, String version, String source, String licence) {}

    private static final int FORMAT = 1;

    private static final JsonMapper JSON =
            JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    /** Sections of a check that did not run are null. */
    static ScanDocument read(String text) {
        JsonNode root;
        try {
            root = JSON.readTree(text);
        } catch (JacksonException e) {
            throw unreadable();
        }
        requireFields(root, "format", "vulnerabilityData", "failed", "secrets", "code", "vulnerabilities",
                "dependencies", "unread", "unparsed");
        if (!root.path("format").isInt() || root.path("format").asInt() != FORMAT) {
            throw new CheckBrokenException("The scanner image and the control plane do not have the same release");
        }
        var dependencies = root.path("dependencies");
        List<Dependency> base = null;
        List<Dependency> change = null;
        if (!dependencies.isNull()) {
            requireFields(dependencies, "base", "change");
            base = list(dependencies.path("base"), ScanDocument::dependency);
            change = list(dependencies.path("change"), ScanDocument::dependency);
        }
        return new ScanDocument(
                root.path("vulnerabilityData").isNull() ? null : text(root, "vulnerabilityData"),
                list(root.path("failed"), node -> {
                    requireFields(node, "tool", "reason");
                    return new Failure(text(node, "tool"), text(node, "reason"));
                }),
                section(root.path("secrets"), node -> {
                    requireFields(node, "rule", "path", "line");
                    return new Secret(text(node, "rule"), text(node, "path"), number(node, "line"));
                }),
                section(root.path("code"), node -> {
                    requireFields(node, "rule", "severity", "category", "weakness", "path", "line");
                    return new Code(text(node, "rule"), text(node, "severity"), text(node, "category"),
                            text(node, "weakness"), text(node, "path"), number(node, "line"));
                }),
                section(root.path("vulnerabilities"), node -> {
                    requireFields(node, "path", "ecosystem", "name", "version", "id", "severity");
                    return new Vulnerability(text(node, "path"), text(node, "ecosystem"), text(node, "name"),
                            text(node, "version"), text(node, "id"), text(node, "severity"));
                }),
                base,
                change,
                list(root.path("unread"), ScanDocument::string),
                list(root.path("unparsed"), ScanDocument::string));
    }

    private static Dependency dependency(JsonNode node) {
        requireFields(node, "path", "ecosystem", "name", "version", "source", "licence");
        return new Dependency(text(node, "path"), text(node, "ecosystem"), text(node, "name"),
                text(node, "version"), text(node, "source"), text(node, "licence"));
    }

    private static void requireFields(JsonNode node, String... fields) {
        if (!node.isObject() || !Set.copyOf(node.propertyNames()).equals(Set.of(fields))) {
            throw unreadable();
        }
    }

    private static <T> List<T> section(JsonNode node, Function<JsonNode, T> entry) {
        return node.isNull() ? null : list(node, entry);
    }

    private static <T> List<T> list(JsonNode node, Function<JsonNode, T> entry) {
        if (!node.isArray()) {
            throw unreadable();
        }
        var list = new ArrayList<T>();
        node.forEach(value -> list.add(entry.apply(value)));
        return list;
    }

    private static String string(JsonNode node) {
        if (!node.isString()) {
            throw unreadable();
        }
        return node.asString();
    }

    private static String text(JsonNode node, String field) {
        return string(node.path(field));
    }

    private static int number(JsonNode node, String field) {
        if (!node.path(field).isInt()) {
            throw unreadable();
        }
        return node.path(field).asInt();
    }

    private static CheckBrokenException unreadable() {
        return new CheckBrokenException("The checks of the scanner wrote a result that cannot be read");
    }
}
