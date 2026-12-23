package dev.asf.changedelivery.core;

import dev.asf.agentexecution.api.StageOutput;
import dev.asf.governance.api.GateRecord;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.api.VerificationRecord;
import java.util.List;
import java.util.regex.Pattern;

/**
 * What a pull request and its commit say about the work. The words of agents are untrusted, and the platform
 * acts on some of them: a mention notifies people, and a closing keyword closes an issue when the pull request
 * merges. So in what agents wrote, these are put in code spans. The intent comes from a person and stays as it is.
 */
public final class PullRequestDescription {

    /** GitHub refuses a longer description. */
    public static final int MAX_BODY = 65_536;

    private static final int MAX_TITLE = 72;
    private static final String CUT = "\n\n_The description was cut at the limit of the platform._\n";

    private static final Pattern DISARM = Pattern.compile(
            "(?i)(?<![\\w`])(?:(?:close[sd]?|fix(?:e[sd])?|resolve[sd]?)[ \\t]*:?[ \\t]+"
                    + "(?:[\\w.-]+/[\\w.-]+)?#\\d+)"
                    + "|(?<![\\w`/])@[\\w][\\w-]*(?:/[\\w][\\w-]*)?"
                    + "|(?<![\\w`])(?:[\\w.-]+/[\\w.-]+)?#\\d+");

    private PullRequestDescription() {}

    /** The first line of the intent, at most 72 characters. */
    public static String title(String intent, WorkItemId workItemId) {
        var line = intent == null ? "" : intent.strip().lines().findFirst().orElse("").strip();
        if (line.isEmpty()) {
            return "Work item " + workItemId;
        }
        return line.length() <= MAX_TITLE ? line : line.substring(0, MAX_TITLE - 1).stripTrailing() + "…";
    }

    /** The title and the trailer that names the work item, and nothing that an agent wrote. */
    public static String commitMessage(String intent, WorkItemId workItemId) {
        return title(intent, workItemId) + "\n\nASF-Work-Item: " + workItemId + "\n";
    }

    /** The message of a commit that a round adds to the branch: the title, and the work item and run it comes from. */
    public static String roundMessage(String intent, WorkItemId workItemId, dev.asf.platform.kernel.RunId run) {
        return title(intent, workItemId) + "\n\nASF-Work-Item: " + workItemId + "\nASF-Run: " + run + "\n";
    }

    /**
     * {@code gates} is null for work without any. {@code publicUrl} is the address of the factory, or null: then
     * the description names the work item without a link.
     */
    public static String body(
            String intent,
            GateRecord gates,
            List<StageOutput> reports,
            List<VerificationRecord> verifications,
            WorkItemId workItemId,
            String publicUrl) {
        var body = new StringBuilder();
        body.append("## Intent\n\n").append(intent == null ? "" : intent.strip()).append("\n\n");
        body.append("## Risk\n\n");
        if (gates == null || gates.assessment() == null) {
            body.append("Not assessed.\n\n");
        } else {
            body.append("Tier ").append(gates.assessment().tier().level()).append('\n');
            for (var reason : gates.assessment().reasons()) {
                body.append("- `").append(reason.rule()).append("` (tier ").append(reason.tier().level()).append(')');
                if (!reason.files().isEmpty()) {
                    body.append(": ").append(codeList(reason.files()));
                }
                if (reason.detail() != null && !reason.detail().isBlank()) {
                    body.append(" — ").append(disarm(reason.detail().strip()));
                }
                body.append('\n');
            }
            body.append('\n');
        }
        body.append("## Approvals\n\n");
        var decided = gates == null ? List.<GateRecord.DecidedGate>of() : gates.gates();
        if (decided.isEmpty()) {
            body.append("No gate: the tier needs no approval.\n\n");
        } else {
            for (var gate : decided) {
                body.append("Gate after `").append(gate.stage()).append("` (tier ")
                        .append(gate.tier().level()).append(")\n");
                for (var decision : gate.decisions()) {
                    body.append("- ").append(decision.approved() ? "Approved" : "Changes requested")
                            .append(" for `").append(decision.role()).append("` by `")
                            .append(decision.approver()).append("` at ").append(decision.decidedAt())
                            .append(", change `").append(decision.change()).append("`\n");
                }
            }
            body.append('\n');
        }
        findings(body, verifications);
        coverage(body, verifications);
        body.append("## Reports of the agents\n\n");
        if (reports.isEmpty()) {
            body.append("None.\n\n");
        }
        for (var report : reports) {
            body.append("### `").append(report.agentRole()).append("`, stage `").append(report.stage())
                    .append("`\n\n_Written by an agent._\n\n")
                    .append(disarm(report.output() == null ? "" : report.output().strip()))
                    .append("\n\n");
        }
        body.append("---\nWork item ");
        if (publicUrl == null || publicUrl.isBlank()) {
            body.append('`').append(workItemId).append('`');
        } else {
            body.append('[').append(workItemId).append("](")
                    .append(publicUrl.replaceAll("/+$", "")).append("/work-items/").append(workItemId).append(')');
        }
        body.append('\n');
        return cut(body.toString());
    }

    /** The open and the accepted findings of the checks. Their words come from the change and are untrusted. */
    private static void findings(StringBuilder body, List<VerificationRecord> verifications) {
        body.append("## Findings of the checks\n\n");
        var none = true;
        for (var verification : verifications) {
            for (var finding : verification.findings()) {
                none = false;
                body.append("- ").append(finding.severity().label()).append(" `").append(finding.category())
                        .append('`');
                if (!finding.path().isEmpty()) {
                    body.append(' ').append(codeList(List.of(
                            finding.path() + (finding.line() > 0 ? ":" + finding.line() : ""))));
                }
                body.append(": ").append(disarm(finding.problem()));
                if (finding.acceptedBy() != null) {
                    body.append(" — accepted by `").append(finding.acceptedBy()).append("`: ")
                            .append(disarm(finding.acceptanceReason()));
                }
                body.append('\n');
            }
        }
        body.append(none ? "None.\n\n" : "\n");
    }

    /** What the factory measured, if a stage required a gain in coverage; nothing for other work. */
    private static void coverage(StringBuilder body, List<VerificationRecord> verifications) {
        verifications.stream()
                .flatMap(verification -> verification.criteria().stream())
                .filter(criterion -> criterion.name().equals(QualityCheck.COVERAGE_GAIN.label()))
                .reduce((_, later) -> later)
                .ifPresent(criterion -> body.append("## Coverage\n\nMeasured by the factory, over the whole repository: ")
                        .append(criterion.measured())
                        .append(".\n\n"));
    }

    /** Puts what the platform would act on in code spans. */
    static String disarm(String text) {
        return DISARM.matcher(text).replaceAll(match -> "`" + match.group() + "`");
    }

    private static String codeList(List<String> items) {
        return items.stream().map(item -> "`" + item.replace("`", "'") + "`").collect(java.util.stream.Collectors.joining(", "));
    }

    private static String cut(String body) {
        if (body.length() <= MAX_BODY) {
            return body;
        }
        var keep = MAX_BODY - CUT.length();
        // Not in the middle of a surrogate pair.
        if (Character.isHighSurrogate(body.charAt(keep - 1))) {
            keep--;
        }
        return body.substring(0, keep) + CUT;
    }
}
