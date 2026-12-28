package dev.asf.preview.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import dev.asf.changedelivery.api.BranchHead;
import dev.asf.governance.api.GateRecords;
import dev.asf.preview.core.domain.model.PreviewVersion;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.workmanagement.api.WorkItemStatus;
import org.junit.jupiter.api.Test;

class VersionChoiceTest {

    private final Fakes fakes = new Fakes();

    @Test
    void showsTheChangeOfTheGate() {
        var show = show();

        assertEquals(PreviewVersion.ofChange(Fakes.CHANGE.digest()), show.version());
        assertEquals(Fakes.CHANGE, show.change().get().change());
    }

    @Test
    void refusesAChangeThatIsNotTheOneOfTheGate() {
        fakes.gate = new GateRecords.OpenGate(true, "another");

        assertInstanceOf(VersionChoice.Keep.class, choose());
    }

    @Test
    void refusesAtAGateAboutASpecificationAndWithoutAGate() {
        fakes.gate = new GateRecords.OpenGate(false, Fakes.CHANGE.digest());
        assertInstanceOf(VersionChoice.Keep.class, choose());

        fakes.gate = null;
        assertInstanceOf(VersionChoice.Keep.class, choose());
    }

    @Test
    void refusesAReviewOfAPullRequestAlsoAtItsGate() {
        fakes.result = CompiledWorkflow.Result.REVIEW;

        assertInstanceOf(VersionChoice.Keep.class, choose());
    }

    @Test
    void keepsTheVersionOfTheApprovalThroughItsDelivery() {
        var approved = show().version();
        fakes.status = WorkItemStatus.DELIVERING;
        assertInstanceOf(VersionChoice.Keep.class, choose());

        fakes.status = WorkItemStatus.IN_REVIEW;
        fakes.gate = null;

        assertEquals(approved, show().version(), "the delivered branch is the change of the gate");
        assertEquals(0, fakes.branchReads);
    }

    @Test
    void showsWhatTheBranchHoldsOncePeoplePushed() {
        fakes.status = WorkItemStatus.IN_REVIEW;
        fakes.head = new BranchHead("head-2", false);

        var show = show();

        assertEquals(PreviewVersion.ofBranch("head-2"), show.version());
        assertEquals(0, fakes.branchReads, "read only when it is started");
        assertEquals(Fakes.BRANCH, show.change().get().change());
        assertEquals(1, fakes.branchReads);
    }

    @Test
    void refusesWithoutAnOpenPullRequest() {
        fakes.status = WorkItemStatus.IN_REVIEW;
        fakes.head = null;

        assertInstanceOf(VersionChoice.Keep.class, choose());
    }

    @Test
    void keepsWhatItShowsWhileAgentsWorkAndBeforeAChange() {
        for (var status : new WorkItemStatus[] {
            WorkItemStatus.RECEIVED, WorkItemStatus.IN_PROGRESS, WorkItemStatus.DELIVERING, WorkItemStatus.PAUSED,
            WorkItemStatus.BLOCKED
        }) {
            fakes.status = status;
            assertInstanceOf(VersionChoice.Keep.class, choose(), status.toString());
        }
    }

    @Test
    void endsWithTheWork() {
        for (var status : new WorkItemStatus[] {WorkItemStatus.DONE, WorkItemStatus.CANCELLED}) {
            fakes.status = status;
            assertInstanceOf(VersionChoice.End.class, choose(), status.toString());
        }
    }

    private VersionChoice.Choice choose() {
        return fakes.versions().choose(fakes.workItem());
    }

    private VersionChoice.Show show() {
        return assertInstanceOf(VersionChoice.Show.class, choose());
    }
}
