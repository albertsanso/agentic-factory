package dev.asf.changedelivery.core;

import dev.asf.agentexecution.api.Diagnosis;
import dev.asf.changedelivery.core.domain.model.DiagnosedBuild;
import java.util.List;

/**
 * What is known of a diagnosis. {@code build} is null until it was prepared, and for a flaky build; {@code checks}
 * are the failed ones; {@code diagnosis} is what the agent wrote, or null.
 */
public record DiagnosisDetails(
        String repository,
        String commit,
        Integer number,
        String url,
        String branch,
        String state,
        boolean repeated,
        List<BuildDetails.Check> checks,
        DiagnosedBuild build,
        Diagnosis diagnosis,
        String commentUrl,
        String reason) {}
