package dev.asf.channels.core;

import dev.asf.operations.api.ActionOutcomes;
import dev.asf.changedelivery.api.ReleaseSignOffs;
import dev.asf.operations.api.DeploymentRegressions;
import dev.asf.channels.core.domain.model.BudgetSpent;
import dev.asf.channels.core.domain.model.MessageContent;
import dev.asf.channels.core.domain.model.MessageKind;
import dev.asf.channels.core.domain.model.WorkResult;
import dev.asf.governance.api.BudgetScope;
import dev.asf.governance.api.GateDecisions;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkItemView;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Everything that is sent to a chat system is written here, from typed values. Of the free text of a work item it takes
 * only the first line of the intent, and nothing that an agent wrote: never the reason why work is blocked, a comment or
 * a question.
 */
public class NoticeText {

    static final int TITLE_LENGTH = 150;

    private final String publicUrl;

    /** {@code publicUrl} is where people reach the portal. */
    public NoticeText(String publicUrl) {
        this.publicUrl = publicUrl.strip().replaceAll("/+$", "");
    }

    /**
     * What names the work. For work from a requirement, its number and part: the title of the part may be the words of
     * the Iteration Planner.
     */
    public static String title(WorkItemView work) {
        var requirement = work.requirement();
        if (requirement != null) {
            return "Requirement " + requirement.number() + ", " + requirement.slice();
        }
        var line = work.description().strip().lines().findFirst().orElse("").strip();
        if (line.length() <= TITLE_LENGTH) {
            return line;
        }
        var end = TITLE_LENGTH - 1;
        // Not between the two halves of one character.
        if (Character.isHighSurrogate(line.charAt(end - 1))) {
            end--;
        }
        return line.substring(0, end) + "…";
    }

    public String link(WorkItemId workItem) {
        return publicUrl + "/portal/work-items/" + workItem.value();
    }

    /** A gate that its reader can decide: with the buttons. */
    private static String what(GateDecisions.Gate gate) {
        return switch (gate.subject()) {
            case SPECIFICATION -> "A specification";
            case CHANGE -> "A change";
            case ACTION -> "An action on production";
        };
    }

    public MessageContent asking(WorkItemView work, GateDecisions.Gate gate, MessageKind kind) {
        var what = what(gate);
        var headline = switch (kind) {
            case FIRST -> what + " waits for your approval";
            case REMINDER -> "Reminder: " + lower(what) + " still waits for your approval";
            case OPERATORS -> what + " is waiting for an approval";
        };
        var decide = new MessageContent.Decide(gate.id(), gate.changeDigest(), gate.needsSignature());
        if (!gate.needsSignature()) {
            return of(headline, work, gateFacts(work, gate), null, decide);
        }
        var facts = new ArrayList<>(gateFacts(work, gate));
        facts.add("Approving needs your signature, which you give in the portal with your password");
        return new MessageContent(
                headline, title(work), facts,
                List.of(new MessageContent.Link("Sign in the portal", link(work.id()))), decide);
    }

    /** A gate that waits, for an operator who cannot decide it. */
    public MessageContent waiting(WorkItemView work, GateDecisions.Gate gate) {
        var what = what(gate);
        return of(what + " is waiting for somebody else to approve it", work, gateFacts(work, gate), null, null);
    }

    public MessageContent decided(WorkItemView work, GateDecisions.Gate gate) {
        var approvers = gate.decisions().stream()
                .filter(GateDecisions.Decision::approved)
                .map(GateDecisions.Decision::approver)
                .distinct()
                .toList();
        var headline = switch (gate.status()) {
            case APPROVED -> "Approved by " + String.join(" and ", approvers);
            case CHANGES_REQUESTED -> gate.decisions().stream()
                            .filter(decision -> !decision.approved())
                            .map(GateDecisions.Decision::approver)
                            .findFirst()
                            .orElse("Somebody")
                    + " asked for changes";
            case WITHDRAWN, OPEN -> "No decision is needed any more";
        };
        return of(headline, work, gateFacts(work, gate), null, null);
    }

    /** The reader can no longer decide. */
    public MessageContent noLongerNeedsYou(WorkItemView work) {
        return of("This no longer needs you", work, List.of(), null, null);
    }

    /** For a reader without access to the project: nothing about the work. */
    public static MessageContent nothing() {
        return new MessageContent("This no longer needs you", null, List.of(), List.of(), null);
    }

    public MessageContent blocked(WorkItemView work) {
        return of("Your work is blocked", work, stageFacts(work), null, null);
    }

    public MessageContent budgetUsedUp(WorkItemView work, BudgetSpent budget) {
        var facts = new ArrayList<>(stageFacts(work));
        facts.add("Budget of " + (budget.scope() == BudgetScope.RUN ? "a run" : "the work item") + ": "
                + usd(budget.budgetUsd()) + ", spent: " + usd(budget.costUsd()));
        return of("A budget is used up", work, facts, null, null);
    }

    public MessageContent goesOn(WorkItemView work) {
        return of("No action is needed any more", work, List.of(), null, null);
    }

    /** {@code pullRequestUrl} may be null. */
    public MessageContent result(WorkItemView work, WorkResult result, String pullRequestUrl) {
        var headline = switch (result) {
            case PULL_REQUEST_OPENED -> "A pull request is open for your work";
            case DONE -> "Your work is done";
            case PULL_REQUEST_CLOSED -> "The pull request of your work was closed without merging";
            case CANCELLED -> "Your work was cancelled";
        };
        return of(headline, work, List.of("Repository: " + work.repository()), pullRequestUrl, null);
    }

    /** A release that its reader can sign. It offers no decision: people sign it in the portal. */
    public MessageContent askingForRelease(
            String project, int number, ReleaseSignOffs.SignOff release, MessageKind kind) {
        var headline = switch (kind) {
            case FIRST -> "A release waits for your approval";
            case REMINDER -> "Reminder: a release still waits for your approval";
            case OPERATORS -> "A release is waiting for an approval";
        };
        var facts = release.needsSignature()
                ? List.of("Approving needs your signature, which you give in the portal with your password")
                : List.<String>of();
        return release(headline, project, number, release.version(), facts);
    }

    /** A release that waits, for an operator who cannot decide it. */
    public MessageContent releaseWaiting(String project, int number, ReleaseSignOffs.SignOff release) {
        return release(
                "A release is waiting for somebody else to approve it", project, number, release.version(), List.of());
    }

    public MessageContent releaseSettled(String project, int number, ReleaseSignOffs.SignOff release) {
        return release("This release no longer waits for approval", project, number, release.version(), List.of());
    }

    public MessageContent releaseNoLongerNeedsYou(String project, int number, ReleaseSignOffs.SignOff release) {
        return release("This no longer needs you", project, number, release.version(), List.of());
    }

    /** Names the project and the version, and nothing else of the release. */
    private MessageContent release(String headline, String project, int number, String version, List<String> facts) {
        var link = publicUrl + "/portal/projects/" + project + "/releases/" + number;
        return new MessageContent(
                headline, project + " " + version, facts,
                List.of(new MessageContent.Link("Open the release", link)), null);
    }

    /** Names the repository, the commit and the numbers of the signals: nothing that anybody wrote. */
    public MessageContent regression(DeploymentRegressions.Regression regression) {
        var facts = new ArrayList<String>();
        facts.add("Repository: " + regression.repository());
        facts.add("Commit: " + regression.commit().substring(0, Math.min(12, regression.commit().length())));
        facts.addAll(regression.signals());
        return new MessageContent(
                "A deployment to production made things worse", null, facts,
                List.of(new MessageContent.Link("Open the factory", publicUrl + "/portal/")), null);
    }

    /** Names the repository and the title that the runbook gives the action. */
    public MessageContent action(ActionOutcomes.Outcome action) {
        var headline = action.state().equals("FAILED")
                ? "An approved action on production did not start"
                : "It is unknown whether an approved action on production started";
        return new MessageContent(
                headline, null,
                List.of("Repository: " + action.repository(), "Action: " + action.action(),
                        "The factory does not start it again."),
                List.of(new MessageContent.Link("Open the factory", publicUrl + "/portal/")), null);
    }

    /** Of the diagnosis it names only where to read it. */
    public MessageContent brokenBranch(WorkItemView work, String commit, String commentUrl) {
        var links = new ArrayList<MessageContent.Link>();
        if (commentUrl != null) {
            links.add(new MessageContent.Link("Read the comment", commentUrl));
        }
        links.add(new MessageContent.Link("Open in the factory", link(work.id())));
        var shortened = commit == null ? "" : commit.substring(0, Math.min(12, commit.length()));
        return new MessageContent(
                "A base branch is broken", title(work),
                List.of("Repository: " + work.repository(), "Commit: " + shortened), links, null);
    }

    private MessageContent of(
            String headline,
            WorkItemView work,
            List<String> facts,
            String pullRequestUrl,
            MessageContent.Decide decide) {
        var links = new ArrayList<MessageContent.Link>();
        if (pullRequestUrl != null) {
            links.add(new MessageContent.Link("Open the pull request", pullRequestUrl));
        }
        links.add(new MessageContent.Link("Open in the factory", link(work.id())));
        return new MessageContent(headline, title(work), facts, links, decide);
    }

    private static List<String> gateFacts(WorkItemView work, GateDecisions.Gate gate) {
        var facts = new ArrayList<>(List.of(
                "Repository: " + work.repository(),
                "Stage: " + gate.stage(),
                "Risk tier: " + gate.tier().level()));
        // Written by the factory and by those who wrote the runbook, not by an agent.
        if (gate.action() != null) {
            facts.add("Action: " + gate.action());
        }
        return List.copyOf(facts);
    }

    private static List<String> stageFacts(WorkItemView work) {
        return work.stage() == null
                ? List.of("Repository: " + work.repository())
                : List.of("Repository: " + work.repository(), "Stage: " + work.stage());
    }

    private static String usd(java.math.BigDecimal amount) {
        return "$" + amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String lower(String what) {
        return Character.toLowerCase(what.charAt(0)) + what.substring(1);
    }
}
