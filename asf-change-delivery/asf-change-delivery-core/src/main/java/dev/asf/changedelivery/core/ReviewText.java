package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.FindingState;
import dev.asf.changedelivery.core.domain.model.PullRequestReview;
import dev.asf.changedelivery.core.domain.model.ReviewFinding;
import dev.asf.changedelivery.core.domain.port.SourceHost.LineComment;
import dev.asf.governance.api.GateRecord;
import dev.asf.platform.kernel.WorkItemId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The review that goes on a pull request. What agents wrote is untrusted: nothing in it notifies anybody, closes
 * an issue or hides the marker of the factory.
 */
public final class ReviewText {

    static final int MAX_COMMENTS = 50;
    private static final int MAX_LISTED = 100;
    private static final int MAX_FINDING = 2_000;
    private static final int MAX_TEST = 500;
    private static final int MAX_TESTS = 20;
    private static final int MAX_OUTPUT = 8_000;
    /** Room that the lists leave for what must be in the text. */
    private static final int RESERVED = 2_000;

    private ReviewText() {}

    /** What one agent says it checked. */
    public record Checked(String agentRole, String output) {}

    /** {@code body} is the summary, with the marker at its end. */
    public record Text(String body, List<LineComment> comments) {}

    /** Ends every review of the factory, and tells it apart from another of the same work item. */
    public static String marker(WorkItemId workItemId) {
        return "<!-- asf-review:" + workItemId + " -->";
    }

    /**
     * {@code risk} is null if nothing was assessed. {@code lines} are those on which the platform accepts a comment;
     * empty puts every finding in the summary. {@code newerCommits} says that the pull request moved on.
     */
    public static Text compose(
            PullRequestReview review,
            GateRecord.Assessment risk,
            List<Checked> checked,
            List<String> suggestedTests,
            Map<String, Set<Integer>> lines,
            boolean newerCommits) {
        var order = Comparator.comparingInt((ReviewFinding f) -> severity(f.severity()))
                .thenComparingInt(ReviewFinding::id);
        var fresh = review.findings().stream().filter(f -> f.state() == FindingState.NEW).sorted(order).toList();
        var open = review.findings().stream().filter(f -> f.state() == FindingState.OPEN).sorted(order).toList();
        var fixed = review.findings().stream().filter(f -> f.state() == FindingState.FIXED).count();

        var comments = new ArrayList<LineComment>();
        var elsewhere = new ArrayList<ReviewFinding>();
        var uncommented = 0;
        for (var finding : fresh) {
            if (finding.line() > 0 && lines.getOrDefault(finding.path(), Set.of()).contains(finding.line())) {
                if (comments.size() < MAX_COMMENTS) {
                    comments.add(new LineComment(finding.path(), finding.line(), comment(finding)));
                } else {
                    uncommented++;
                }
            } else {
                elsewhere.add(finding);
            }
        }

        var body = new StringBuilder("## Automated review\n\n")
                .append("Written by agents of the software factory. It is advice: it does not approve this pull ")
                .append("request, request changes or merge it.\n\n")
                .append("Reviewed commit: `").append(review.imported().head()).append("`.");
        if (newerCommits) {
            body.append(" Newer commits were pushed since and were not looked at.");
        }
        body.append("\n\n");
        if (fresh.isEmpty() && open.isEmpty()) {
            body.append("The agents found nothing to report.");
        } else {
            body.append("Findings: ").append(fresh.size()).append(" new");
            if (!comments.isEmpty()) {
                body.append(" (").append(comments.size()).append(" commented beside the code)");
            }
            body.append(", ").append(open.size()).append(" still open from earlier reviews.");
        }
        if (fixed > 0) {
            body.append(' ').append(fixed).append(" earlier finding(s) fixed.");
        }
        body.append("\n\n");
        risk(body, risk);
        var cut = uncommented;
        cut += list(body, "New findings not shown beside the code", elsewhere);
        cut += list(body, "Still open from earlier reviews", open);
        if (!suggestedTests.isEmpty()) {
            body.append("### Suggested tests\n\n");
            var shown = 0;
            for (var test : suggestedTests) {
                var item = "- " + safe(test, MAX_TEST).replace('\n', ' ') + "\n";
                if (shown == MAX_TESTS || body.length() + item.length() > PullRequestDescription.MAX_BODY - RESERVED) {
                    break;
                }
                body.append(item);
                shown++;
            }
            if (shown < suggestedTests.size()) {
                body.append("\n").append(suggestedTests.size() - shown).append(" more suggested test(s) are not shown.\n");
            }
            body.append('\n');
        }
        body.append("### What was checked\n\n");
        for (var report : checked) {
            var section = "#### `" + report.agentRole().replace("`", "'") + "`\n\n"
                    + safe(report.output().strip(), MAX_OUTPUT) + "\n\n";
            if (body.length() + section.length() <= PullRequestDescription.MAX_BODY - RESERVED) {
                body.append(section);
            } else {
                body.append("The report of `").append(report.agentRole()).append("` is too long to show here.\n\n");
            }
        }
        body.append("The factory's own scans for secrets, unsafe code, dependencies and weakened tests did not run ")
                .append("on this pull request.\n\n");
        if (cut > 0) {
            body.append(cut).append(" finding(s) are not shown here because of the limits of a review. All of them ")
                    .append("are at work item `").append(review.workItemId()).append("`.\n\n");
        }
        body.append(marker(review.workItemId()));
        return new Text(body.toString(), List.copyOf(comments));
    }

    private static void risk(StringBuilder body, GateRecord.Assessment risk) {
        if (risk == null) {
            body.append("### Risk: not assessed\n\n");
            return;
        }
        body.append("### Risk: tier ").append(risk.tier().level()).append("\n\n");
        for (var reason : risk.reasons()) {
            body.append("- `").append(reason.rule().replace("`", "'")).append("` (tier ").append(reason.tier().level()).append(')');
            if (!reason.files().isEmpty()) {
                body.append(": ").append(reason.files().stream()
                        .limit(10)
                        .map(file -> "`" + file.replace("`", "'") + "`")
                        .collect(Collectors.joining(", ")));
            }
            if (reason.detail() != null && !reason.detail().isBlank()) {
                body.append(" — ").append(safe(reason.detail().strip(), MAX_TEST));
            }
            body.append('\n');
        }
        body.append('\n');
    }

    /** Returns how many did not fit. */
    private static int list(StringBuilder body, String title, List<ReviewFinding> findings) {
        if (findings.isEmpty()) {
            return 0;
        }
        body.append("### ").append(title).append("\n\n");
        var shown = 0;
        for (var finding : findings) {
            var item = new StringBuilder("- **").append(severityName(finding.severity())).append("** ")
                    .append(code(finding.category()));
            if (!finding.path().isEmpty()) {
                item.append(' ').append(code(finding.path() + (finding.line() > 0 ? ":" + finding.line() : "")));
            }
            item.append(": ").append(safe(finding.problem(), MAX_FINDING).replace("\n", "\n  "));
            if (!finding.consequence().isBlank()) {
                item.append("\n  Consequence: ").append(safe(finding.consequence(), MAX_FINDING).replace("\n", "\n  "));
            }
            item.append('\n');
            if (shown == MAX_LISTED || body.length() + item.length() > PullRequestDescription.MAX_BODY - RESERVED) {
                break;
            }
            body.append(item);
            shown++;
        }
        body.append('\n');
        return findings.size() - shown;
    }

    private static String comment(ReviewFinding finding) {
        var text = new StringBuilder("**").append(severityName(finding.severity())).append("** ")
                .append(code(finding.category())).append(": ").append(safe(finding.problem(), MAX_FINDING));
        if (!finding.consequence().isBlank()) {
            text.append("\n\nConsequence: ").append(safe(finding.consequence(), MAX_FINDING));
        }
        return text.append("\n\n_Written by an agent._").toString();
    }

    private static String code(String text) {
        return "`" + text.replace("`", "'").replace('\n', ' ') + "`";
    }

    /**
     * Cut to {@code max} characters, without anything that the platform would act on. A line whose backticks do not
     * pair up loses them, as they would otherwise open the code spans that defuse it.
     */
    static String safe(String text, int max) {
        var cut = text.length() <= max ? text : text.substring(0, max) + " [cut]";
        var lines = cut.replace("<!--", "&lt;!--").lines()
                .map(line -> line.chars().filter(c -> c == '`').count() % 2 == 0 ? line : line.replace('`', '\''))
                .collect(Collectors.joining("\n"));
        return PullRequestDescription.disarm(lines);
    }

    private static int severity(String severity) {
        return switch (severity) {
            case "high" -> 0;
            case "medium" -> 1;
            default -> 2;
        };
    }

    private static String severityName(String severity) {
        return switch (severity) {
            case "high" -> "high";
            case "medium" -> "medium";
            default -> "low";
        };
    }
}
