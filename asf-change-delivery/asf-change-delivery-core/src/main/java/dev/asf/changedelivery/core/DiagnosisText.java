package dev.asf.changedelivery.core;

import dev.asf.agentexecution.api.Diagnosis;
import dev.asf.changedelivery.core.domain.model.BuildDiagnosis;
import dev.asf.changedelivery.core.domain.model.DiagnosedBuild;
import dev.asf.changedelivery.core.domain.model.FailedCheck;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The comment about a failed build. What the agent wrote is untrusted: nothing in it notifies anybody, closes an
 * issue or hides the marker of the factory. It holds no log, only what the agent quotes.
 */
public final class DiagnosisText {

    private static final int MAX_EXPLANATION = 20_000;
    private static final int MAX_TEXT = 2_000;
    private static final int MAX_ENTRIES = 20;

    private DiagnosisText() {}

    /** Ends every comment of the factory about a build, and tells it apart from another of the same work item. */
    public static String marker(WorkItemId workItemId) {
        return "<!-- asf-diagnosis:" + workItemId + " -->";
    }

    /** {@code newer} says what happened since, such as newer commits; null if nothing did. */
    public static String compose(BuildDiagnosis diagnosis, Diagnosis found, String newer) {
        var build = diagnosis.build();
        var text = new StringBuilder("## Build diagnosis\n\n")
                .append("Written by an agent of the software factory. It is advice: nothing was changed.\n\n")
                .append("Commit: `").append(diagnosis.commit()).append("`. ")
                .append(build.repeated()
                        ? "The build failed again when it was run again."
                        : "The build was not run again.");
        if (newer != null) {
            text.append(' ').append(newer);
        }
        text.append("\n\n**Cause:** ").append(cause(found.cause())).append("\n\n");
        if (!found.explanation().isBlank()) {
            text.append(ReviewText.safe(found.explanation().strip(), MAX_EXPLANATION)).append("\n\n");
        }
        if (found.suspectedFlaky()) {
            text.append("The agent suspects that this failure is flaky. That is a suspicion of an agent: ")
                    .append("the build counts as broken.\n\n");
        }
        if (!found.evidence().isEmpty()) {
            text.append("### Evidence\n\n");
            found.evidence().stream().limit(MAX_ENTRIES).forEach(entry -> {
                text.append("- ");
                if (!entry.check().isBlank()) {
                    text.append(code(entry.check())).append(' ');
                }
                if (!entry.file().isBlank()) {
                    text.append(code(entry.file() + (entry.line() > 0 ? ":" + entry.line() : ""))).append(' ');
                }
                text.append(ReviewText.safe(entry.text().strip(), MAX_TEXT).replace("\n", "\n  ")).append('\n');
            });
            text.append('\n');
        }
        // Only the commits that the agent was given: any other is made up.
        Set<String> given = build.commits().stream().map(DiagnosedBuild.Commit::sha).collect(Collectors.toSet());
        var suspects = found.suspectCommits().stream().filter(s -> given.contains(s.commit())).toList();
        if (!suspects.isEmpty()) {
            text.append("### Commits to suspect\n\n");
            suspects.stream().limit(MAX_ENTRIES).forEach(suspect -> text.append("- `").append(suspect.commit())
                    .append("`: ").append(ReviewText.safe(suspect.reason().strip(), MAX_TEXT).replace("\n", "\n  "))
                    .append('\n'));
            text.append('\n');
        }
        section(text, "Suggested fix", found.suggestedFix());
        section(text, "What was tried", found.tried());
        checks(text, build.checks().stream().map(c -> new FailedCheck(c.name(), c.url())).toList());
        build.otherChecks().forEach(name -> text.append("- ").append(code(name)).append('\n'));
        return text.append('\n').append(marker(diagnosis.workItemId())).toString();
    }

    /** What the factory says about a flaky build, on its own: no agent looked at it. */
    public static String flaky(BuildDiagnosis diagnosis, List<FailedCheck> checks) {
        var text = new StringBuilder("## Build diagnosis: flaky\n\n")
                .append("Written by the software factory.\n\n")
                .append("Commit: `").append(diagnosis.commit()).append("`. The checks below failed and passed when ")
                .append("they were run again for the same commit. No agent looked at them, and no change is ")
                .append("proposed.\n\n");
        checks(text, checks);
        return text.append('\n').append(marker(diagnosis.workItemId())).toString();
    }

    private static void checks(StringBuilder text, List<FailedCheck> checks) {
        text.append("### Failed checks\n\n");
        for (var check : checks) {
            text.append("- ").append(code(check.name()));
            if (check.url() != null && check.url().startsWith("https://") && !check.url().contains(")")) {
                text.append(" ([log](").append(check.url()).append("))");
            }
            text.append('\n');
        }
    }

    private static void section(StringBuilder text, String title, String content) {
        if (!content.isBlank()) {
            text.append("### ").append(title).append("\n\n")
                    .append(ReviewText.safe(content.strip(), MAX_EXPLANATION)).append("\n\n");
        }
    }

    private static String cause(String cause) {
        return switch (cause) {
            case "code" -> "a defect in the code";
            case "test" -> "a defect in a test";
            case "dependency" -> "a dependency";
            case "configuration" -> "the configuration of the build";
            case "infrastructure" -> "the infrastructure";
            default -> "not found";
        };
    }

    private static String code(String text) {
        return "`" + text.replace("`", "'").replace('\n', ' ') + "`";
    }
}
