package dev.asf.quality.core;

import dev.asf.platform.kernel.Severity;
import dev.asf.quality.core.domain.model.Acceptance;
import dev.asf.quality.core.domain.model.Criterion;
import dev.asf.quality.core.domain.model.Finding;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Writes and reads the artifacts of verifications, and the findings of the reports of agents. */
public final class CheckReports {

    /** The type and version of the artifact, and the role that its report is shown under. */
    public static final String TYPE = "check-report";

    public static final String VERSION = "1.0.0";
    public static final String ROLE = "factory-checks";

    private static final JsonMapper JSON = new JsonMapper();

    private CheckReports() {}

    public static byte[] write(CheckReport report) {
        var root = JSON.createObjectNode();
        root.put("output", report.output());
        root.put("defectsFound", report.defectsFound());
        var findings = root.putArray("findings");
        for (var finding : report.findings()) {
            var entry = findings.addObject()
                    .put("severity", finding.severity().label())
                    .put("category", finding.category())
                    .put("rule", finding.rule())
                    .put("path", finding.path())
                    .put("line", finding.line())
                    .put("problem", finding.problem())
                    .put("consequence", finding.consequence())
                    .put("fingerprint", finding.fingerprint());
            if (finding.accepted() != null) {
                entry.put("acceptedBy", finding.accepted().by());
                entry.put("acceptanceReason", finding.accepted().reason());
            }
        }
        var criteria = root.putArray("criteria");
        for (var criterion : report.criteria()) {
            criteria.addObject()
                    .put("name", criterion.name())
                    .put("required", criterion.required())
                    .put("measured", criterion.measured())
                    .put("met", criterion.met());
        }
        if (report.vulnerabilityData() != null) {
            root.put("vulnerabilityData", report.vulnerabilityData());
        }
        return JSON.writeValueAsBytes(root);
    }

    public static CheckReport read(byte[] content) {
        var root = JSON.readTree(content);
        var findings = new ArrayList<Finding>();
        for (var entry : root.path("findings")) {
            var finding = finding(entry, entry.path("fingerprint").asString(null));
            var by = entry.path("acceptedBy").asString(null);
            findings.add(by == null
                    ? finding
                    : finding.accepted(new Acceptance(by, entry.path("acceptanceReason").asString(""), null)));
        }
        var criteria = new ArrayList<Criterion>();
        root.path("criteria").forEach(entry -> criteria.add(new Criterion(
                entry.path("name").asString(""),
                entry.path("required").asString(""),
                entry.path("measured").asString(""),
                entry.path("met").asBoolean(false))));
        return new CheckReport(
                root.path("output").asString(""),
                root.path("defectsFound").asBoolean(false),
                List.copyOf(findings),
                List.copyOf(criteria),
                root.path("vulnerabilityData").asString(null));
    }

    /** The findings of the report of an agent; entries without a known severity are not findings of this shape. */
    public static List<Finding> findingsOfAgentReport(byte[] content) {
        var findings = new ArrayList<Finding>();
        for (var entry : JSON.readTree(content).path("findings")) {
            if (entry.isObject() && Severity.of(entry.path("severity").asString("")).isPresent()) {
                findings.add(finding(entry, null));
            }
        }
        return findings;
    }

    private static Finding finding(JsonNode entry, String fingerprint) {
        return new Finding(
                Severity.of(entry.path("severity").asString("")).orElseThrow(),
                entry.path("category").asString(""),
                entry.path("rule").asString(""),
                entry.path("path").asString(""),
                entry.path("line").asInt(0),
                entry.path("problem").asString(""),
                entry.path("consequence").asString(""),
                fingerprint);
    }

    /** Findings as a Markdown list. */
    public static String list(List<Finding> findings) {
        var text = new StringBuilder();
        for (var finding : findings) {
            text.append("\n- ").append(finding.severity().label()).append(' ').append(finding.category());
            if (!finding.path().isEmpty()) {
                text.append(" `").append(finding.path())
                        .append(finding.line() > 0 ? ":" + finding.line() : "").append('`');
            }
            text.append(": ").append(finding.problem());
            if (finding.accepted() != null) {
                text.append(" (accepted by ").append(finding.accepted().by()).append(": ")
                        .append(finding.accepted().reason()).append(')');
            }
        }
        return text.toString();
    }
}
