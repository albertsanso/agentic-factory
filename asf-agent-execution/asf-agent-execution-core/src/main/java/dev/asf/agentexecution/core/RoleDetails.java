package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.ReviewCounts;
import java.util.List;

/**
 * A role with every published version, lowest first. {@code canary} is the version that a running canary tries, or null.
 * {@code mayDecide} says whether the person who asks may publish versions, stop evaluations and withdraw canaries.
 */
public record RoleDetails(
        String role,
        String released,
        String canary,
        boolean hasSuite,
        boolean mayDecide,
        List<Version> versions,
        Choices choices) {

    /**
     * {@code additionalTools} are those for which it needs or needed a second person, as things are now. {@code actions}
     * is null for a person who decides nothing. {@code withheldTools} are its external tools that no run gets now.
     * {@code reviews} is what reviews of automatic merges said of the changes that it wrote, null if none was reviewed.
     */
    public record Version(
            VersionSettings settings,
            VersionScore score,
            List<String> additionalTools,
            Actions actions,
            List<WithheldTool> withheldTools,
            ReviewCounts reviews) {}

    public record WithheldTool(String name, String reason) {}

    /** {@code approve} and {@code decline} are null for a version that needs no second person. */
    public record Actions(Action evaluate, Action canary, Action release, Action approve, Action decline) {}

    /** {@code refusal} says why it is not possible, and is null if it is. */
    public record Action(boolean possible, boolean needsReason, String refusal) {}

    /**
     * What a new version can choose from. Efforts go from the least to the most. {@code externalTools} says more about
     * those of {@code tools} that are of external servers.
     */
    public record Choices(
            List<String> models, List<String> efforts, List<String> tools, List<ExternalChoice> externalTools) {}

    /** {@code description} is what its server wrote; {@code withheld} is null if runs can get the tool. */
    public record ExternalChoice(String name, String description, String withheld) {}
}
