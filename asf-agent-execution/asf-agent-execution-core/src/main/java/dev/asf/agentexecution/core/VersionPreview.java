package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.AgentDefinitionCheck.Problem;
import java.util.List;

/**
 * What would be published. {@code changedSettings} are names. A second operator must approve it if there are
 * {@code additionalTools}. {@code equalTo} is a published version that it does not differ from, or null. It can be
 * published if there are neither {@code problems} nor an equal version; another may take {@code version} before.
 */
public record VersionPreview(
        String role,
        String base,
        String version,
        List<String> changedSettings,
        List<String> additionalTools,
        String equalTo,
        List<Problem> problems) {}
