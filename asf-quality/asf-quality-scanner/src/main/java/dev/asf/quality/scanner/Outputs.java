package dev.asf.quality.scanner;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the JSON of the tools. Anything that has not the expected form is a failure of the tool. {@code paths} turns a
 * path of the scanned copy into the one of the repository.
 */
final class Outputs {

    private static final JsonMapper JSON = new JsonMapper();

    private Outputs() {}

    static List<Document.Secret> gitleaks(byte[] output, UnaryOperator<String> paths) {
        var findings = new ArrayList<Document.Secret>();
        var root = read("gitleaks", output);
        if (!root.isArray()) {
            throw malformed("gitleaks");
        }
        for (var finding : root) {
            findings.add(new Document.Secret(
                    text("gitleaks", finding, "RuleID"),
                    paths.apply(text("gitleaks", finding, "File")),
                    number("gitleaks", finding, "StartLine")));
        }
        return findings;
    }

    /** The findings of Opengrep, and the files that it could only read in part. */
    record Opengrep(List<Document.Code> findings, List<String> unparsed) {}

    /**
     * @param rulePrefix what the identifiers of rules start with: the folder of the rules, with dots
     */
    static Opengrep opengrep(byte[] output, String rulePrefix, UnaryOperator<String> paths) {
        var root = read("opengrep", output);
        var findings = new ArrayList<Document.Code>();
        for (var result : array("opengrep", root, "results")) {
            var extra = result.path("extra");
            var rule = text("opengrep", result, "check_id");
            var weakness = extra.path("metadata").path("cwe");
            findings.add(new Document.Code(
                    rule.startsWith(rulePrefix) ? rule.substring(rulePrefix.length()) : rule,
                    text("opengrep", extra, "severity"),
                    extra.path("metadata").path("category").asString(""),
                    (weakness.isArray() ? weakness.path(0) : weakness).asString(""),
                    paths.apply(text("opengrep", result, "path")),
                    number("opengrep", result.path("start"), "line")));
        }
        var unparsed = new LinkedHashSet<String>();
        for (var error : array("opengrep", root, "errors")) {
            // A file that is read in part is still matched; anything worse means that the scan is not complete.
            if (!error.path("level").asString("").equals("warn")) {
                throw new ToolFailure("opengrep reported an error of type "
                        + (error.path("type").isString() ? error.path("type").asString() : "other"));
            }
            var path = error.path("path").asString("");
            if (!path.isEmpty()) {
                unparsed.add(paths.apply(path));
            }
        }
        return new Opengrep(findings, List.copyOf(unparsed));
    }

    static List<Document.Vulnerability> vulnerabilities(byte[] output, UnaryOperator<String> paths) {
        var findings = new ArrayList<Document.Vulnerability>();
        for (var result : array("osv-scanner", read("osv-scanner", output), "results")) {
            var path = paths.apply(text("osv-scanner", result.path("source"), "path"));
            for (var entry : array("osv-scanner", result, "packages")) {
                var found = entry.path("package");
                // The score of each group, for advisories that name no severity of their own.
                var scores = new HashMap<String, Double>();
                for (var group : entry.path("groups")) {
                    var score = group.path("max_severity").asString("");
                    if (!score.isEmpty()) {
                        group.path("ids").forEach(id -> scores.put(id.asString(), Double.parseDouble(score)));
                    }
                }
                for (var vulnerability : entry.path("vulnerabilities")) {
                    var id = text("osv-scanner", vulnerability, "id");
                    findings.add(new Document.Vulnerability(
                            path,
                            text("osv-scanner", found, "ecosystem"),
                            text("osv-scanner", found, "name"),
                            text("osv-scanner", found, "version"),
                            id,
                            severity(vulnerability.path("database_specific").path("severity").asString(""),
                                    scores.get(id))));
                }
            }
        }
        return findings;
    }

    /** The packages that OSV-Scanner reports with this advisory, by the ID that it gives it or one of its aliases. */
    static List<FindDocument.Match> advisory(byte[] output, String id, UnaryOperator<String> paths) {
        var matches = new ArrayList<FindDocument.Match>();
        for (var result : array("osv-scanner", read("osv-scanner", output), "results")) {
            var path = paths.apply(text("osv-scanner", result.path("source"), "path"));
            for (var entry : array("osv-scanner", result, "packages")) {
                var found = entry.path("package");
                for (var vulnerability : entry.path("vulnerabilities")) {
                    var names = new ArrayList<String>();
                    names.add(text("osv-scanner", vulnerability, "id"));
                    vulnerability.path("aliases").forEach(alias -> names.add(alias.asString("")));
                    if (names.stream().anyMatch(id::equalsIgnoreCase)) {
                        matches.add(new FindDocument.Match(
                                path, text("osv-scanner", found, "name"), text("osv-scanner", found, "version")));
                        break;
                    }
                }
            }
        }
        return matches;
    }

    /** The licences that OSV-Scanner was told by deps.dev, by ecosystem, name and version. */
    static java.util.Map<String, String> licences(byte[] output) {
        var licences = new HashMap<String, String>();
        for (var result : array("osv-scanner", read("osv-scanner", output), "results")) {
            for (var entry : result.path("packages")) {
                var found = entry.path("package");
                var names = new ArrayList<String>();
                entry.path("licenses").forEach(licence -> names.add(licence.asString()));
                names.removeIf(name -> name.isBlank() || name.equalsIgnoreCase("UNKNOWN"));
                if (!names.isEmpty()) {
                    licences.put(
                            found.path("ecosystem").asString("") + " " + found.path("name").asString("") + " "
                                    + found.path("version").asString(""),
                            String.join(" AND ", names));
                }
            }
        }
        return licences;
    }

    private static String severity(String named, Double score) {
        switch (named.toUpperCase(Locale.ROOT)) {
            case "CRITICAL" -> {
                return "critical";
            }
            case "HIGH" -> {
                return "high";
            }
            case "MODERATE", "MEDIUM" -> {
                return "medium";
            }
            case "LOW" -> {
                return "low";
            }
            default -> {
                if (score == null) {
                    return "unknown";
                }
                // The bands of CVSS.
                return score >= 9 ? "critical" : score >= 7 ? "high" : score >= 4 ? "medium" : "low";
            }
        }
    }

    private static JsonNode read(String tool, byte[] output) {
        try {
            var root = JSON.readTree(output);
            if (root == null || root.isMissingNode() || root.isNull()) {
                throw malformed(tool);
            }
            return root;
        } catch (JacksonException e) {
            throw malformed(tool);
        }
    }

    private static JsonNode array(String tool, JsonNode node, String field) {
        var value = node.path(field);
        if (!value.isArray()) {
            throw malformed(tool);
        }
        return value;
    }

    private static String text(String tool, JsonNode node, String field) {
        var value = node.path(field);
        if (!value.isString()) {
            throw malformed(tool);
        }
        return value.asString();
    }

    private static int number(String tool, JsonNode node, String field) {
        var value = node.path(field);
        if (!value.isInt()) {
            throw malformed(tool);
        }
        return value.asInt();
    }

    private static ToolFailure malformed(String tool) {
        return new ToolFailure(tool + " wrote a result that cannot be read");
    }
}
