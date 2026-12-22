package dev.asf.changedelivery.core.domain.model;

/**
 * A finding of a review. {@code id} counts within the pull request and {@code agentRole} is who reported it.
 * {@code path} is empty for a finding about no file, {@code line} 0 for the whole file. Its words are those of an
 * agent.
 */
public record ReviewFinding(
        int id,
        String agentRole,
        String severity,
        String category,
        String path,
        int line,
        String problem,
        String consequence,
        FindingState state) {

    public ReviewFinding withState(FindingState changed) {
        return new ReviewFinding(id, agentRole, severity, category, path, line, problem, consequence, changed);
    }
}
