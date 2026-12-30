package dev.asf.changedelivery.core;

import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.core.domain.model.PackFile;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseContents;
import dev.asf.changedelivery.core.domain.model.ReleaseItem;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.model.ReleaseSubmission;
import dev.asf.changedelivery.core.domain.model.SignOff;
import dev.asf.changedelivery.core.domain.model.Statement;
import dev.asf.governance.api.ProvenanceRecords;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.quality.api.VerificationRecords;
import dev.asf.workmanagement.api.ReleaseTraces;
import dev.asf.workmanagement.api.WorkItemApi;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes the files of an audit pack when a release is submitted, before anybody signs, so that people sign what is in
 * it. It holds no conversation, argument of a tool call or prompt, only the hashes that provenance has of them.
 */
public class AuditPackComposer {

    public static final String FORMAT = "asf-audit-pack/1";
    public static final String MANIFEST = "manifest.json";
    public static final String MATRIX = "traceability.csv";
    public static final String SIGN_OFF = "sign-off.json";
    public static final String NOT_SIGNED = "not-signed.json";

    /** Whose reports the pack holds. */
    private static final Set<String> REPORTING = Set.of("tester", "reviewer", "security");

    private static final JsonMapper JSON =
            JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

    private final ProvenanceRecords provenance;
    private final VerificationRecords verifications;
    private final StageResults results;
    private final ReleaseTraces traces;
    private final WorkItemApi workItems;

    public AuditPackComposer(
            ProvenanceRecords provenance,
            VerificationRecords verifications,
            StageResults results,
            ReleaseTraces traces,
            WorkItemApi workItems) {
        this.provenance = provenance;
        this.verifications = verifications;
        this.results = results;
        this.traces = traces;
        this.workItems = workItems;
    }

    /** The files of a pack, the manifest among them; {@code manifestSha256} names all of them. */
    public record Composed(UUID id, List<PackFile> files, String manifestSha256) {}

    public Composed compose(Release release, List<ReleaseItem> items, WorkflowRef workflow) {
        var files = new TreeMap<String, PackFile>();
        var missing = new ArrayList<Map<String, Object>>();
        var mergeCommits = new LinkedHashMap<WorkItemId, String>();
        var policies = new TreeSet<String>();
        var workflows = new TreeSet<String>();
        for (var item : items) {
            var id = item.workItemId();
            var record = provenance.of(id).orElse(null);
            if (record == null) {
                missing.add(missing(id, "PROVENANCE: the work item is not known"));
            } else {
                add(files, "work-items/" + id.value() + ".json", record.document());
                record.missing().forEach(link -> missing.add(missing(id, link)));
                if (record.mergeCommit() != null) {
                    mergeCommits.put(id, record.mergeCommit());
                }
                if (record.policyVersion() != null) {
                    policies.add(record.policyVersion());
                }
            }
            workItems.find(id).ifPresent(work -> workflows.add(String.valueOf(work.workflow())));
            add(files, "reports/" + id.value() + ".json", json(reports(id)));
        }
        add(files, MATRIX, matrix(release, items, mergeCommits));
        add(files, "scope.json", json(scope(items)));
        add(files, "statements.json", json(release.statements().stream().map(AuditPackComposer::statement).toList()));
        add(files, "notes.txt", release.notes() != null
                ? release.notes()
                : ReleaseChanges.of(release.ranges(), items).text());
        add(files, "outside-changes.json", json(outside(release)));

        var manifest = new LinkedHashMap<String, Object>();
        manifest.put("format", FORMAT);
        manifest.put("project", release.project());
        manifest.put("release", release.number());
        manifest.put("version", release.version());
        manifest.put("commits", release.ranges().stream()
                .filter(range -> !range.nothingNew())
                .map(AuditPackComposer::commits)
                .toList());
        manifest.put("workflow", String.valueOf(workflow));
        manifest.put("workflowsOfWork", workflows);
        manifest.put("policies", policies);
        manifest.put("missing", missing);
        manifest.put("files", files.values().stream()
                .map(file -> ordered("name", file.name(), "sha256", file.sha256()))
                .toList());
        var written = new PackFile(MANIFEST, bytes(json(manifest)));
        files.put(MANIFEST, written);
        return new Composed(UUID.randomUUID(), List.copyOf(files.values()), written.sha256());
    }

    /** Added by the last signature, in the same transaction. */
    public static PackFile signOff(ReleaseSubmission submission) {
        return new PackFile(SIGN_OFF, bytes(json(ordered(
                "digest", submission.digest(),
                "manifestSha256", submission.auditPackSha256(),
                "decisions", submission.decisions().stream().map(AuditPackComposer::decision).toList()))));
    }

    /** Marks a pack whose submission ended without its sign-off: {@code why} is REFUSED, TAKEN_BACK or CANCELLED. */
    public static PackFile notSigned(String why, String person, Instant at) {
        return new PackFile(NOT_SIGNED, bytes(json(ordered("reason", why, "by", person, "at", at.toString()))));
    }

    private Map<String, Object> reports(WorkItemId id) {
        return ordered(
                "note", "The texts of findings and reports were written by agents and are not checked",
                "verifications", verifications.latest(id),
                "reports", results.agentReports(id).stream()
                        .filter(report -> REPORTING.contains(report.agentRole()))
                        .toList());
    }

    /** The decisions about the scope of the iterations that started the work. */
    private List<Map<String, Object>> scope(List<ReleaseItem> items) {
        var ids = items.stream().map(ReleaseItem::workItemId).toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        var byIteration = new TreeMap<Integer, ReleaseTraces.Iteration>();
        traces.of(ids).stream()
                .map(ReleaseTraces.Trace::iteration)
                .filter(java.util.Objects::nonNull)
                .forEach(iteration -> byIteration.merge(iteration.number(), iteration, AuditPackComposer::joined));
        return byIteration.values().stream()
                .map(iteration -> ordered(
                        "iteration", iteration.number(),
                        "decisions", iteration.scopeDecisions().stream()
                                .map(decision -> ordered(
                                        "role", decision.role(),
                                        "person", decision.person(),
                                        "approved", decision.approved(),
                                        "decidedAt", String.valueOf(decision.decidedAt()),
                                        "meaning", decision.meaning()))
                                .toList()))
                .toList();
    }

    private static ReleaseTraces.Iteration joined(ReleaseTraces.Iteration one, ReleaseTraces.Iteration other) {
        var all = java.util.stream.Stream.concat(one.scopeDecisions().stream(), other.scopeDecisions().stream())
                .distinct()
                .sorted(Comparator.comparing(ReleaseTraces.Decision::decidedAt))
                .toList();
        return new ReleaseTraces.Iteration(one.number(), all);
    }

    /**
     * A row for each criterion of a work item, one for a work item without any, and one for each change from outside,
     * each with the tests that cover it or the statements about it.
     */
    private static String matrix(
            Release release, List<ReleaseItem> items, Map<WorkItemId, String> mergeCommits) {
        var csv = new StringBuilder(
                "requirement,version,criterion,work_item,pull_request,merge_commit,tests,statement\n");
        var pullRequests = release.ranges().stream()
                .filter(range -> range.contents() != null)
                .flatMap(range -> range.contents().work().stream())
                .collect(Collectors.toMap(
                        ReleaseContents.Work::workItemId, ReleaseContents.Work::pullRequest, (first, _) -> first));
        for (var item : items) {
            var requirement = item.requirement();
            var reason = stated(release.statements(), "reason:" + item.workItemId().value());
            var criteria = new ArrayList<ReleaseItem.Criterion>(item.criteria());
            if (criteria.isEmpty()) {
                criteria.add(null);
            }
            for (var criterion : criteria) {
                var covering = criterion == null
                        ? ""
                        : stated(release.statements(), ReleaseReadiness.criterionKey(item, criterion.id()));
                row(csv,
                        requirement == null ? null : requirement.number(),
                        requirement == null ? null : requirement.version(),
                        criterion == null ? null : criterion.id(),
                        item.workItemId().value(),
                        pullRequests.get(item.workItemId()),
                        mergeCommits.get(item.workItemId()),
                        criterion == null || !criterion.covered() ? "" : String.join("; ", criterion.tests()),
                        join(covering, reason));
            }
        }
        for (var range : release.ranges()) {
            if (range.contents() == null) {
                continue;
            }
            for (var change : range.contents().outside()) {
                row(csv, null, null, null, null, change.pullRequest(), change.commit(), "",
                        stated(release.statements(), ReleaseReadiness.outsideKey(range.repository(), change)));
            }
        }
        return csv.toString();
    }

    private static String stated(List<Statement> statements, String key) {
        return statements.stream()
                .filter(statement -> statement.covers().contains(key))
                .map(statement -> statement.author() + ": " + statement.text())
                .collect(Collectors.joining("; "));
    }

    private static String join(String one, String other) {
        return one.isEmpty() ? other : other.isEmpty() ? one : one + "; " + other;
    }

    private static void row(StringBuilder csv, Object... values) {
        for (var i = 0; i < values.length; i++) {
            csv.append(i == 0 ? "" : ",").append(field(values[i]));
        }
        csv.append('\n');
    }

    /** Quoted, and kept from being read as a formula by a spreadsheet, as agents and people wrote some of it. */
    private static String field(Object value) {
        var text = value == null ? "" : value.toString();
        if (!text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }

    private static List<Map<String, Object>> outside(Release release) {
        return release.ranges().stream()
                .filter(range -> range.contents() != null)
                .flatMap(range -> range.contents().outside().stream()
                        .map(change -> ordered(
                                "repository", range.repository(),
                                "pullRequest", change.pullRequest(),
                                "url", change.url(),
                                "title", change.title(),
                                "commit", change.commit(),
                                "author", change.author(),
                                "commits", change.commits())))
                .toList();
    }

    private static Map<String, Object> commits(ReleaseRange range) {
        return ordered("repository", range.repository(), "from", range.from(), "head", range.head());
    }

    private static Map<String, Object> statement(Statement statement) {
        return ordered(
                "id", statement.id().toString(),
                "author", statement.author(),
                "at", statement.at().toString(),
                "text", statement.text(),
                "covers", statement.covers());
    }

    private static Map<String, Object> decision(SignOff decision) {
        return ordered(
                "role", decision.role(),
                "person", decision.person(),
                "approved", decision.approved(),
                "decidedAt", decision.decidedAt().toString(),
                "meaning", decision.meaning());
    }

    private static Map<String, Object> missing(WorkItemId id, String link) {
        return ordered("workItem", id.value().toString(), "link", link);
    }

    private static Map<String, Object> ordered(Object... pairs) {
        var map = new LinkedHashMap<String, Object>();
        for (var i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }

    private static String json(Object value) {
        return JSON.writeValueAsString(value) + "\n";
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static void add(Map<String, PackFile> files, String name, String content) {
        files.put(name, new PackFile(name, bytes(content)));
    }
}
