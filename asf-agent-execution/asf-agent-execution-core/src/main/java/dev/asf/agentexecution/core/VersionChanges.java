package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentVersion;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * What a person changes in a version to make a new one. Null leaves a setting as it is. A context limit of 0 means no
 * context pack. What is not here, a person changes in a folder.
 */
public record VersionChanges(
        String prompt, String model, String effort, List<String> tools, Integer calls, Integer contextTokens) {

    /** The names of the settings whose value differs from that of {@code base}. The order of tools means nothing. */
    public List<String> changed(AgentVersion base) {
        var changed = new ArrayList<String>();
        note(changed, "prompt", prompt, base.prompt());
        note(changed, "model", model, base.model());
        note(changed, "effort", effort, base.effort());
        note(changed, "tools", tools == null ? null : new LinkedHashSet<>(tools), new LinkedHashSet<>(base.tools()));
        note(changed, "calls", calls, base.callLimit());
        note(changed, "contextTokens", contextTokens, base.contextTokens());
        return List.copyOf(changed);
    }

    private static void note(List<String> changed, String setting, Object value, Object before) {
        if (value != null && !Objects.equals(value, before)) {
            changed.add(setting);
        }
    }
}
