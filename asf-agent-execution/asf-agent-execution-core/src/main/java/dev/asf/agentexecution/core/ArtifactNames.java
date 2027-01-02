package dev.asf.agentexecution.core;

import java.util.List;

/** The artifact types and the stage that agent execution stores and reads. */
public final class ArtifactNames {

    /** The type of a report; the version is that of the agent version that produced it. */
    public static final String REPORT = "report";

    /** A report from before types existed: the same shape as {@code report}, never validated. */
    public static final String LEGACY_REPORT = "legacy-report";

    public static final List<String> REPORTS = List.of(REPORT, LEGACY_REPORT);

    /** What the factory found when it checked a stage itself; later runs read it like a report. */
    public static final String CHECK_REPORT = "check-report";

    /** All that a run is given of the work before it. */
    public static final List<String> HISTORY = List.of(REPORT, LEGACY_REPORT, CHECK_REPORT);

    /**
     * What an intent comes to before code is written. It is no report: later runs get only the version that the
     * requester approved, with their instructions, and nobody reads it among the claims of agents.
     */
    public static final String SPECIFICATION = "specification";

    /** The version of a report that says which tests cover each acceptance criterion. */
    public static final String CRITERIA_REPORT_VERSION = "4.0.0";

    public static final String CHANGE_SET = "change-set";
    public static final String CHANGE_SET_VERSION = "2.0.0";

    /** How a planning agent split the work into tasks. No report either: a later run gets its task with its instructions. */
    public static final String PLAN = "plan";

    /**
     * What an agent says about a failed build. No report either: no later run reads it, and it goes to people only.
     */
    public static final String DIAGNOSIS = "diagnosis";
    public static final String INCIDENT_REPORT = "incident-report";

    /** What an agent proposes for the scope of an iteration. No work item has one. */
    public static final String SCOPE_PROPOSAL = "scope-proposal";

    /** A draft of the notes of a release. No work item has one either. */
    public static final String RELEASE_NOTES = "release-notes";

    /**
     * The change of a run that worked on one task. It becomes part of a {@code change-set}, which is what everybody else
     * reads, only when it is merged.
     */
    public static final String TASK_CHANGE_SET = "task-change-set";
    public static final String TASK_CHANGE_SET_VERSION = "1.0.0";

    /** The stage of the change sets that no run produced: those that delivery imports from a branch. */
    public static final String DELIVERY_STAGE = "delivery";

    private ArtifactNames() {}
}
