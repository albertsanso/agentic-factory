package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.RequirementVersion;
import dev.asf.workmanagement.core.domain.model.Slice;
import java.util.List;
import java.util.Set;

/**
 * A requirement with everything that follows from its work. {@code versions} are oldest first; {@code criteria} are
 * those of the latest one. {@code pieces} are the work items that the version in force, or else the latest, becomes.
 * {@code obstacle} says why it cannot be started, or is null, and
 * {@code deploymentsRecorded} whether the workflow of the project has releases.
 */
public record RequirementDetails(
        RequirementSummary summary,
        int revision,
        List<RequirementVersion> versions,
        List<Criterion> criteria,
        List<Piece> pieces,
        List<Work> work,
        List<RequirementSummary> children,
        List<RequirementSummary> dependencies,
        Set<RequirementAction> actions,
        String obstacle,
        boolean deploymentsRecorded) {

    /** {@code tests} are those that the Tester named, and {@code servedBy} the work items that count for it. */
    public record Criterion(String id, String text, boolean covered, List<String> tests, List<WorkItemId> servedBy) {}

    /** {@code workItem} is null while it has not started; {@code waitsFor} are the slices that must be done first. */
    public record Piece(int version, Slice slice, WorkItemId workItem, List<String> waitsFor) {}

    /** {@code pullRequest} is null before one is open, and where the repository gets none. */
    public record Work(RequirementWork item, List<String> tests, Integer pullRequest, String pullRequestUrl) {}
}
