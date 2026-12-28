package dev.asf.preview.core;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.governance.api.GateRecords;
import dev.asf.preview.core.domain.model.PreviewVersion;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.util.function.Supplier;

/** Which version of the change of a work item a preview shows. Versions that agents still work on are not shown. */
public class VersionChoice {

    public sealed interface Choice {}

    /**
     * Show this version. {@code change} reads it, which for a branch asks the platform; it gives the version that it
     * read, which may be newer than {@code version}.
     */
    public record Show(PreviewVersion version, Supplier<Read> change) implements Choice {}

    public record Read(PreviewVersion version, CodeChange change) {}

    /** A preview goes on with what it shows; none can be started, for this reason. */
    public record Keep(String refusal) implements Choice {}

    /** The work ended: so does its preview. */
    public record End(String reason) implements Choice {}

    private final RunApi runs;
    private final GateRecords gates;
    private final ChangeDeliveryApi delivery;
    private final Workflows workflows;

    public VersionChoice(RunApi runs, GateRecords gates, ChangeDeliveryApi delivery, Workflows workflows) {
        this.runs = runs;
        this.gates = gates;
        this.delivery = delivery;
        this.workflows = workflows;
    }

    public Choice choose(WorkItemView workItem) {
        var workflow = workflows.find(workItem.workflow()).orElse(null);
        if (workflow != null && workflow.result() != CompiledWorkflow.Result.CHANGE) {
            return new Keep("This work item reviews a pull request and has no change of its own to preview");
        }
        return switch (workItem.status()) {
            case DONE, CANCELLED -> new End("The work ended");
            case AWAITING_APPROVAL -> atGate(workItem);
            case IN_REVIEW -> onBranch(workItem);
            case RECEIVED -> new Keep("No change was offered yet");
            case IN_PROGRESS, DELIVERING, PAUSED, BLOCKED -> new Keep(workItem.status() == WorkItemStatus.IN_PROGRESS
                    ? "Agents are still working on the change"
                    : "No change waits for approval, and no pull request is open");
        };
    }

    private Choice atGate(WorkItemView workItem) {
        var gate = gates.openGate(workItem.id()).orElse(null);
        if (gate == null || !gate.aboutChange()) {
            return new Keep("No change waits for approval: a preview shows a change, not a specification");
        }
        var change = runs.changes(workItem.id()).orElse(null);
        if (change == null || !change.digest().equals(gate.changeDigest())) {
            return new Keep("The change is not the one that waits for approval");
        }
        return shownAsStored(change);
    }

    private Choice onBranch(WorkItemView workItem) {
        var head = delivery.branchHead(workItem.id()).orElse(null);
        if (head == null) {
            return new Keep("No pull request is open");
        }
        if (head.delivered()) {
            // The branch holds what was delivered: the same change as the gate showed, under the same name, though Git
            // would write it differently if read from the branch.
            var change = runs.changes(workItem.id()).orElse(null);
            if (change != null) {
                return shownAsStored(change);
            }
        }
        var version = PreviewVersion.ofBranch(head.head());
        return new Show(version, () -> {
            var found = delivery.branchChange(workItem.id())
                    .orElseThrow(() -> new IllegalStateException("The pull request is gone"));
            return new Read(
                    PreviewVersion.ofBranch(found.head()), new CodeChange(found.baseCommit(), found.patch()));
        });
    }

    private static Show shownAsStored(CodeChange change) {
        var version = PreviewVersion.ofChange(change.digest());
        return new Show(version, () -> new Read(version, change));
    }
}
