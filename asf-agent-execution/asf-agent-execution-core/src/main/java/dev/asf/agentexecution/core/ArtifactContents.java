package dev.asf.agentexecution.core;

import dev.asf.platform.kernel.RunId;
import dev.asf.knowledge.api.StoredArtifact;
import dev.asf.platform.kernel.Patch;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The content of the artifacts that agent execution stores, and how to read it back. */
public final class ArtifactContents {

    private static final JsonMapper JSON = new JsonMapper();

    private ArtifactContents() {}

    /** The report of a worker that sent only its text. */
    public static String report(String output, boolean defectsFound) {
        return JSON.createObjectNode()
                .put("output", output == null ? "" : output)
                .put("defectsFound", defectsFound)
                .toString();
    }

    /**
     * The text of a report: its {@code output} if it has one, else all of it, followed by its findings if it has some
     * of the shape of {@code report@2.0.0}, and by what it says about the acceptance criteria if it is a
     * {@code report@4.0.0}.
     */
    public static String reportText(byte[] content) {
        var report = JSON.readTree(new String(content, StandardCharsets.UTF_8));
        var output = report.get("output");
        if (output == null || !output.isString()) {
            return report.toString();
        }
        var findings = findings(report);
        var criteria = claims(report);
        if (findings.isEmpty() && criteria.isEmpty()) {
            return output.asString();
        }
        var text = new StringBuilder(output.asString().strip());
        if (!findings.isEmpty()) {
            findings(text, findings);
        }
        if (!criteria.isEmpty()) {
            criteria(text, criteria);
        }
        return text.toString();
    }

    private static void criteria(StringBuilder text, List<CriteriaCoverage.Claim> criteria) {
        heading(text, "## Acceptance criteria\n");
        for (var criterion : criteria) {
            text.append("\n- ").append(criterion.id()).append(": ");
            if (criterion.holds()) {
                text.append("covered by `").append(String.join("`, `", criterion.tests())).append('`');
            } else {
                text.append("not covered");
                if (!criterion.reason().isBlank()) {
                    text.append(": ").append(criterion.reason());
                }
            }
        }
    }

    private static void heading(StringBuilder text, String heading) {
        if (!text.isEmpty()) {
            text.append("\n\n");
        }
        text.append(heading);
    }

    private static void findings(StringBuilder text, List<JsonNode> findings) {
        heading(text, "## Findings\n");
        for (var finding : findings) {
            var path = finding.path("path").asString("");
            var line = finding.path("line").asInt(0);
            text.append("\n- ").append(finding.path("severity").asString(""))
                    .append(' ').append(finding.path("category").asString(""));
            if (!path.isEmpty()) {
                text.append(" `").append(path).append(line > 0 ? ":" + line : "").append('`');
            }
            text.append(": ").append(finding.path("problem").asString(""));
            var acceptedBy = finding.path("acceptedBy").asString("");
            if (!acceptedBy.isEmpty()) {
                text.append(" (accepted by ").append(acceptedBy).append(": ")
                        .append(finding.path("acceptanceReason").asString("")).append(')');
            }
            var consequence = finding.path("consequence").asString("");
            if (!consequence.isEmpty()) {
                text.append("\n  Consequence: ").append(consequence);
            }
        }
    }

    /** What a report says about the acceptance criteria; none if it is of a type that cannot say it. */
    static List<CriteriaCoverage.Claim> criteria(byte[] content) {
        return claims(JSON.readTree(new String(content, StandardCharsets.UTF_8)));
    }

    /** The entries of {@code criteria} that have {@code covered}; a check report uses the field for something else. */
    private static List<CriteriaCoverage.Claim> claims(JsonNode report) {
        var claims = new ArrayList<CriteriaCoverage.Claim>();
        report.path("criteria").forEach(entry -> {
            if (entry.isObject() && entry.has("covered")) {
                claims.add(new CriteriaCoverage.Claim(
                        entry.path("id").asString(""),
                        entry.path("covered").asBoolean(false),
                        texts(entry.path("tests")),
                        entry.path("reason").asString("")));
            }
        });
        return claims;
    }

    static SpecificationDetails.Content specification(byte[] content) {
        return specification(JSON.readTree(new String(content, StandardCharsets.UTF_8)));
    }

    private static SpecificationDetails.Content specification(JsonNode specification) {
        var criteria = new ArrayList<SpecificationDetails.Criterion>();
        specification.path("criteria").forEach(criterion -> criteria.add(new SpecificationDetails.Criterion(
                criterion.path("id").asString("").strip(), criterion.path("text").asString(""))));
        return new SpecificationDetails.Content(
                specification.path("summary").asString(""),
                criteria,
                texts(specification.path("assumptions")),
                texts(specification.path("outOfScope")),
                specification.path("designNotes").asString(""));
    }

    static PlanDetails.Content plan(byte[] content) {
        return plan(JSON.readTree(new String(content, StandardCharsets.UTF_8)));
    }

    private static PlanDetails.Content plan(JsonNode plan) {
        var tasks = new ArrayList<PlanDetails.Task>();
        plan.path("tasks").forEach(task -> tasks.add(new PlanDetails.Task(
                task.path("id").asString("").strip(),
                task.path("title").asString(""),
                task.path("description").asString(""),
                ids(task.path("dependsOn")),
                ids(task.path("criteria")),
                texts(task.path("areas")))));
        return new PlanDetails.Content(plan.path("summary").asString(""), tasks);
    }

    static ReleaseNotesDetails releaseNotes(byte[] content) {
        var notes = JSON.readTree(new String(content, StandardCharsets.UTF_8));
        var sections = new ArrayList<ReleaseNotesDetails.Section>();
        notes.path("sections").forEach(section -> {
            var entries = new ArrayList<ReleaseNotesDetails.Entry>();
            section.path("entries").forEach(entry -> entries.add(new ReleaseNotesDetails.Entry(
                    entry.path("text").asString(""), texts(entry.path("workItems")))));
            sections.add(new ReleaseNotesDetails.Section(section.path("title").asString(""), entries));
        });
        return new ReleaseNotesDetails(notes.path("summary").asString(""), sections);
    }

    static ScopeProposalDetails scopeProposal(byte[] content) {
        return scopeProposal(JSON.readTree(new String(content, StandardCharsets.UTF_8)));
    }

    private static ScopeProposalDetails scopeProposal(JsonNode proposal) {
        var judged = new ArrayList<ScopeProposalDetails.Judged>();
        proposal.path("requirements").forEach(one -> {
            var items = new ArrayList<ScopeProposalDetails.Item>();
            one.path("workItems").forEach(item -> items.add(new ScopeProposalDetails.Item(
                    item.path("id").asString("").strip(),
                    item.path("title").asString("").strip(),
                    item.path("description").asString("").strip(),
                    ids(item.path("criteria")),
                    ids(item.path("dependsOn")))));
            judged.add(new ScopeProposalDetails.Judged(
                    one.path("requirement").asInt(0),
                    one.path("servesGoal").asBoolean(false),
                    one.path("reason").asString("").strip(),
                    items));
        });
        return new ScopeProposalDetails(proposal.path("summary").asString(""), judged);
    }

    /**
     * What the schema of a proposal cannot say about it.
     *
     * @param candidates the requirements that the agent was given
     * @return what is wrong with it, or empty
     */
    public static Optional<String> scopeProposalProblem(
            String report, List<ScopeProposalDetails.Candidate> candidates) {
        try {
            return ScopeProposalRules.problem(scopeProposal(JSON.readTree(report)), candidates);
        } catch (JacksonException e) {
            // The store rejects it against its schema.
            return Optional.empty();
        }
    }

    private static List<String> ids(JsonNode list) {
        return texts(list).stream().map(String::strip).distinct().toList();
    }

    /**
     * What the schema of a plan cannot say about it.
     *
     * @param criteria the IDs of the approved acceptance criteria
     * @return what is wrong with it, or empty
     */
    public static Optional<String> planProblem(String report, List<String> criteria) {
        try {
            return PlanRules.problem(plan(JSON.readTree(report)), criteria);
        } catch (JacksonException e) {
            // The store rejects it against its schema.
            return Optional.empty();
        }
    }

    static IncidentReportDetails incidentReport(RunId run, byte[] content) {
        var report = JSON.readTree(new String(content, StandardCharsets.UTF_8));
        var candidates = new ArrayList<IncidentReportDetails.Candidate>();
        report.path("candidates").forEach(entry -> candidates.add(new IncidentReportDetails.Candidate(
                entry.path("cause").asString(""), entry.path("evidence").asString(""))));
        var services = new ArrayList<String>();
        report.path("affectedServices").forEach(entry -> services.add(entry.asString("")));
        var suspects = new ArrayList<IncidentReportDetails.Suspect>();
        report.path("suspectChanges").forEach(entry -> suspects.add(new IncidentReportDetails.Suspect(
                entry.path("commit").asString(""), entry.path("reason").asString(""))));
        return new IncidentReportDetails(
                run,
                report.path("summary").asString(""),
                report.path("conclusive").asBoolean(false),
                candidates,
                services,
                suspects,
                report.path("action").asString(""),
                report.path("tried").asString(""));
    }

    static DiagnosisDetails diagnosis(RunId run, byte[] content) {
        var diagnosis = JSON.readTree(new String(content, StandardCharsets.UTF_8));
        var evidence = new ArrayList<DiagnosisDetails.Evidence>();
        diagnosis.path("evidence").forEach(entry -> evidence.add(new DiagnosisDetails.Evidence(
                entry.path("check").asString(""),
                entry.path("file").asString(""),
                entry.path("line").asInt(0),
                entry.path("text").asString(""))));
        var suspects = new ArrayList<DiagnosisDetails.Suspect>();
        diagnosis.path("suspectCommits").forEach(entry -> suspects.add(new DiagnosisDetails.Suspect(
                entry.path("commit").asString(""), entry.path("reason").asString(""))));
        return new DiagnosisDetails(
                run,
                diagnosis.path("cause").asString("unknown"),
                diagnosis.path("suspectedFlaky").asBoolean(false),
                diagnosis.path("explanation").asString(""),
                evidence,
                suspects,
                diagnosis.path("suggestedFix").asString(""),
                diagnosis.path("tried").asString(""));
    }

    private static List<String> texts(JsonNode list) {
        var texts = new ArrayList<String>();
        list.forEach(entry -> {
            if (entry.isString() && !entry.asString().isBlank()) {
                texts.add(entry.asString());
            }
        });
        return texts;
    }

    /**
     * What the schema of a specification cannot say about it, for the same reason as with findings.
     *
     * @return what is wrong with it, or empty
     */
    public static Optional<String> specificationProblem(String report) {
        SpecificationDetails.Content specification;
        try {
            specification = specification(JSON.readTree(report));
        } catch (JacksonException e) {
            // The store rejects it against its schema.
            return Optional.empty();
        }
        if (specification.summary().isBlank()) {
            return Optional.of("The specification has no summary");
        }
        if (specification.criteria().isEmpty()) {
            return Optional.of("The specification has no acceptance criterion");
        }
        var ids = new HashSet<String>();
        for (var criterion : specification.criteria()) {
            if (criterion.id().isEmpty()) {
                return Optional.of("The specification has a criterion without an ID");
            }
            if (criterion.text().isBlank()) {
                return Optional.of("The criterion %s of the specification has no text".formatted(criterion.id()));
            }
            if (!ids.add(criterion.id())) {
                return Optional.of("The specification has two criteria with the ID " + criterion.id());
            }
        }
        return Optional.empty();
    }

    /**
     * As {@link #specificationProblem(String)}, for work that implements a part of a requirement: every criterion of
     * that part must keep its ID, as this is what links the requirement to tests. Further ones are allowed.
     *
     * @param required the IDs of these criteria
     * @return what is wrong with it, or empty
     */
    public static Optional<String> specificationProblem(String report, List<String> required) {
        return specificationProblem(report, required, "requirement");
    }

    /** As {@link #specificationProblem(String, List)}, for the criteria that the {@code source} demands. */
    public static Optional<String> specificationProblem(String report, List<String> required, String source) {
        var problem = specificationProblem(report);
        if (problem.isPresent() || required.isEmpty()) {
            return problem;
        }
        SpecificationDetails.Content specification;
        try {
            specification = specification(JSON.readTree(report));
        } catch (JacksonException e) {
            // The store rejects it against its schema.
            return Optional.empty();
        }
        var ids = specification.criteria().stream().map(SpecificationDetails.Criterion::id).toList();
        var missing = required.stream().filter(id -> !ids.contains(id)).toList();
        return missing.isEmpty()
                ? Optional.empty()
                : Optional.of("The specification leaves out criteria of the %s: %s"
                        .formatted(source, String.join(", ", missing)));
    }

    /** A report taken apart; content that is no report of this shape gives its text alone. */
    public static ReportDetails agentReport(String stage, String agentRole, byte[] content) {
        var report = JSON.readTree(new String(content, StandardCharsets.UTF_8));
        var output = report.get("output");
        var tests = new ArrayList<String>();
        report.path("suggestedTests").forEach(test -> {
            if (test.isString() && !test.asString().isBlank()) {
                tests.add(test.asString());
            }
        });
        var earlier = new ArrayList<ReportDetails.EarlierFinding>();
        report.path("earlierFindings").forEach(entry -> {
            if (entry.path("id").isInt()) {
                earlier.add(new ReportDetails.EarlierFinding(
                        entry.path("id").asInt(),
                        "fixed".equals(entry.path("state").asString("")),
                        entry.path("reason").asString("")));
            }
        });
        return new ReportDetails(
                stage,
                agentRole,
                output != null && output.isString() ? output.asString() : report.toString(),
                findings(report).stream()
                        .map(finding -> new ReportDetails.Finding(
                                finding.path("severity").asString(""),
                                finding.path("category").asString(""),
                                finding.path("path").asString(""),
                                finding.path("line").asInt(0),
                                finding.path("problem").asString(""),
                                finding.path("consequence").asString("")))
                        .toList(),
                tests,
                earlier);
    }

    /**
     * What the schema of a report cannot say about its findings, as the model's output format has no limits of numbers
     * or lengths.
     *
     * @return what is wrong with the findings of a report, or empty
     */
    public static Optional<String> findingsProblem(String report) {
        JsonNode parsed;
        try {
            parsed = JSON.readTree(report);
        } catch (JacksonException e) {
            // The store rejects it against its schema.
            return Optional.empty();
        }
        for (var finding : findings(parsed)) {
            if (finding.path("line").asInt(0) < 0) {
                return Optional.of("The report has a finding with a line below 0");
            }
            if (finding.path("problem").asString("").isBlank()) {
                return Optional.of("The report has a finding without a problem");
            }
        }
        return Optional.empty();
    }

    /** The entries of {@code findings} that have a severity; other types may use the field for something else. */
    private static List<JsonNode> findings(JsonNode report) {
        var findings = new ArrayList<JsonNode>();
        var list = report.get("findings");
        if (list != null && list.isArray()) {
            list.forEach(finding -> {
                if (finding.isObject() && finding.has("severity")) {
                    findings.add(finding);
                }
            });
        }
        return findings;
    }

    /**
     * The change that a {@code change-set} artifact holds. From {@code 2.0.0} the content is the patch and the rest is in
     * the attributes; {@code 1.0.0}, stored by earlier releases, is JSON that holds all three.
     */
    public static RunChanges changeSet(StoredArtifact artifact) {
        var record = artifact.record();
        if (record.type().equals(ArtifactNames.TASK_CHANGE_SET)) {
            return attributed(artifact);
        }
        return switch (record.schemaVersion()) {
            case "1.0.0" -> {
                JsonNode change = JSON.readTree(new String(artifact.content(), StandardCharsets.UTF_8));
                yield new RunChanges(
                        change.get("baseCommit").asString(),
                        Patch.of(change.get("patch").asString().getBytes(StandardCharsets.UTF_8)),
                        change.get("threeWay").asBoolean());
            }
            case "2.0.0" -> attributed(artifact);
            default -> throw new IllegalStateException("Cannot read a change set of version " + record.schemaVersion());
        };
    }

    private static RunChanges attributed(StoredArtifact artifact) {
        var attributes = artifact.record().attributes();
        return new RunChanges(
                attributes.get(StageReports.BASE_COMMIT),
                Patch.of(artifact.content()),
                Boolean.parseBoolean(attributes.get(StageReports.THREE_WAY)));
    }
}
