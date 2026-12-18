package dev.asf.agentexecution.core;

import java.util.List;

/** The artifact types and the stage that agent execution stores and reads. */
public final class ArtifactNames {

    /** The type of a report; the version is that of the agent version that produced it. */
    public static final String REPORT = "report";

    /** A report from before types existed: the same shape as {@code report}, never validated. */
    public static final String LEGACY_REPORT = "legacy-report";

    public static final List<String> REPORTS = List.of(REPORT, LEGACY_REPORT);

    public static final String CHANGE_SET = "change-set";
    public static final String CHANGE_SET_VERSION = "1.0.0";

    /** The stage of the change sets that no run produced: those that delivery imports from a branch. */
    public static final String DELIVERY_STAGE = "delivery";

    private ArtifactNames() {}
}
