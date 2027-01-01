package dev.asf.changedelivery.core;

import java.util.Set;
import dev.asf.workmanagement.api.BriefView;
import dev.asf.workmanagement.api.WorkItemView;
import dev.asf.agentexecution.api.Specification;
import dev.asf.agentexecution.api.StageOutput;
import dev.asf.governance.api.GateRecord;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.api.VerificationRecord;
import java.util.List;
import java.util.Optional;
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

    private static final Pattern BACKTICKS = Pattern.compile("`+");

    /** After each of these a space keeps the platform from acting: before a number or a name. */
    private static final Pattern ACTS =
            Pattern.compile("(?i)#(?=\\d)|\\bGH-(?=\\d)|@(?=\\w)|(?<=/issues)/(?=\\d)|(?<=/pull)/(?=\\d)");

    private PullRequestDescription() {}

    /** The first line of the intent, at most 72 characters. */
    public static String title(String intent, WorkItemId workItemId) {
        var line = intent == null ? "" : intent.strip().lines().findFirst().orElse("").strip();
        if (line.isEmpty()) {
            return "Work item " + workItemId;
        }
        return line.length() <= MAX_TITLE ? line : line.substring(0, MAX_TITLE - 1).stripTrailing() + "…";
    }

    private static final Set<String> NEVER_ALLOWED = Set.of("NOT_ALLOWED", "TIER", "NOT_ASSESSED", "WORKFLOW");

    /**
     * What a new pull request says if the factory may merge it: the project lets it merge the tier of the change at
     * this moment, and the repository names checks. {@code reasons} are the codes of what governance has against it
     * now. Empty otherwise.
     */
    public static String mergeNotice(List<String> reasons, List<String> namedChecks) {
        return namedChecks.isEmpty() || reasons.stream().anyMatch(NEVER_ALLOWED::contains)
                ? ""
                : "## Merging\n\nThe factory merges this pull request without a person once its checks pass, unless "
                        + "somebody reviews it with a comment or a request for changes, pushes to it or makes it a draft."
                        + "\n\n";
    }

    /** As {@code body}, with a {@link #mergeNotice} before the line that names the work item. */
    public static String withNotice(String body, String notice) {
        var end = body.lastIndexOf("---\nWork item ");
        if (notice.isEmpty() || end < 0) {
            return body;
        }
        return cut(body.substring(0, end) + notice + body.substring(end));
    }

    /**
     * The intent as titles and commit messages may hold it. Both are plain text, in which a closing keyword acts, so for
     * the work of an issue the references and mentions are broken apart.
     */
    public static String titled(String intent, WorkItemView.Issue issue) {
        if (issue == null || intent == null) {
            return intent;
        }
        return ACTS.matcher(intent).replaceAll("$0 ");
    }

    /** {@code owner/name#12}, from the address of the issue. */
    private static String reference(WorkItemView.Issue issue) {
        var parts = java.net.URI.create(issue.url()).getPath().split("/");
        return parts.length < 3 ? "#" + issue.number() : parts[1] + "/" + parts[2] + "#" + issue.number();
    }

    /** Its fence is longer than any run of backticks in the text. */
    private static String fenced(String content) {
        var longest = 0;
        var matcher = BACKTICKS.matcher(content);
        while (matcher.find()) {
            longest = Math.max(longest, matcher.group().length());
        }
        var fence = "`".repeat(Math.max(3, longest + 1));
        return fence + "\n" + content + "\n" + fence;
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
     * {@code specification} is the approved one, and null for work without any, and so is {@code gates}. {@code factory} is where people reach the factory: without an
     * address, the description names the work item without a link.
     */
    public static String body(
            String intent,
            Specification specification,
            GateRecord gates,
            List<StageOutput> reports,
            List<VerificationRecord> verifications,
            WorkItemId workItemId,
            FactoryAddress factory) {
        return body(intent, specification, gates, reports, verifications, workItemId, factory, null);
    }

    /** As above; {@code brief} is that of the campaign of the work item, or null. */
    public static String body(
            String intent,
            Specification specification,
            GateRecord gates,
            List<StageOutput> reports,
            List<VerificationRecord> verifications,
            WorkItemId workItemId,
            FactoryAddress factory,
            BriefView brief) {
        return body(intent, specification, gates, reports, verifications, workItemId, factory, brief, null);
    }

    /**
     * As above; {@code issue} is that which asked for the work, or null. The description of the pull request of such
     * work closes it, and shows the intent in a fence, as anybody may have written what the issue says.
     */
    public static String body(
            String intent,
            Specification specification,
            GateRecord gates,
            List<StageOutput> reports,
            List<VerificationRecord> verifications,
            WorkItemId workItemId,
            FactoryAddress factory,
            BriefView brief,
            WorkItemView.Issue issue) {
        var body = new StringBuilder();
        var asked = intent == null ? "" : intent.strip();
        if (issue != null) {
            body.append("Closes ").append(reference(issue)).append("\n\n");
            asked = fenced(asked);
        }
        body.append("## Intent\n\n").append(asked).append("\n\n");
        if (specification != null) {
            specification(body, specification, gates, brief);
        }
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
        var decided = gates == null ? List.<GateRecord.DecidedGate>of() : gates.aboutTheChange();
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
        var address = factory.of(workItemId);
        if (address == null) {
            body.append('`').append(workItemId).append('`');
        } else {
            body.append('[').append(workItemId).append("](").append(address).append(')');
        }
        body.append('\n');
        return cut(body.toString());
    }

    /** What the requester approved, and which tests cover it. An agent wrote all of it, so nothing in it acts. */
    private static void specification(
            StringBuilder body, Specification specification, GateRecord gates, BriefView brief) {
        body.append("## Specification\n\n_Version ").append(specification.number());
        if (specification.runId() == null) {
            // No agent wrote it, and no gate is about it.
            body.append(", the brief of its campaign");
            if (brief != null) {
                body.append(", approved by `").append(brief.approvedBy()).append("` at ").append(brief.approvedAt());
            }
        } else {
            body.append(", written by the agent `").append(specification.agentRole()).append('`');
            approval(specification, gates).ifPresent(decision -> body.append(" and approved by `")
                    .append(decision.approver()).append("` at ").append(decision.decidedAt()));
        }
        body.append("._\n\n").append(disarm(specification.summary().strip())).append("\n\n### Acceptance criteria\n\n");
        var coverage = specification.coverage();
        for (var criterion : specification.criteria()) {
            body.append("- ").append(codeList(List.of(criterion.id()))).append(' ').append(line(criterion.text()));
            var covered = coverage == null
                    ? null
                    : coverage.criteria().stream()
                            .filter(entry -> entry.id().equals(criterion.id()))
                            .findFirst()
                            .orElse(null);
            body.append("\n  - ");
            if (covered == null || covered.state() == Specification.State.NOT_REPORTED) {
                body.append("**Not reported:** no agent said whether a test covers it");
            } else if (covered.state() == Specification.State.COVERED) {
                body.append("Covered by ").append(codeList(covered.tests()));
            } else {
                body.append("**No test covers it**");
                if (!covered.reason().isBlank()) {
                    body.append(": ").append(line(covered.reason()));
                }
            }
            body.append('\n');
        }
        body.append('\n');
        if (coverage != null) {
            body.append("_The coverage is what the agent `").append(coverage.agentRole()).append("` reports._\n\n");
        }
        list(body, "### Assumptions", specification.assumptions());
        list(body, "### Out of scope", specification.outOfScope());
        if (!specification.designNotes().isBlank()) {
            body.append("### Design notes\n\n").append(disarm(specification.designNotes().strip())).append("\n\n");
        }
    }

    private static Optional<GateRecord.Decision> approval(Specification specification, GateRecord gates) {
        return gates == null
                ? Optional.empty()
                : gates.gates().stream()
                        .filter(gate -> gate.subject() == GateRecord.Subject.SPECIFICATION)
                        .flatMap(gate -> gate.decisions().stream())
                        .filter(decision -> decision.approved() && decision.change().equals(specification.sha256()))
                        .reduce((_, later) -> later);
    }

    private static void list(StringBuilder body, String heading, List<String> entries) {
        if (entries.isEmpty()) {
            return;
        }
        body.append(heading).append("\n\n");
        entries.forEach(entry -> body.append("- ").append(line(entry)).append('\n'));
        body.append('\n');
    }

    /** Text that stays in its entry of a list. */
    private static String line(String text) {
        return disarm(text.strip().replaceAll("\\s+", " "));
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
