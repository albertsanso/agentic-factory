package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.PublishedVersion;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;

/**
 * Whether a set of tools goes beyond what its role was trusted with. It does unless one single approved version has all
 * of them: two harmless halves, such as reading secrets and running commands, may be harmful together.
 */
public final class ToolScope {

    private ToolScope() {}

    /**
     * The tools for which a second person is needed, sorted, and empty if none is. They are those that the closest
     * approved version lacks, which is {@code base} if several are as close.
     */
    public static List<String> additional(
            Collection<String> tools, AgentVersionNumber base, List<PublishedVersion> ofRole) {
        return ofRole.stream()
                .filter(published -> published.approval().usable())
                .sorted(Comparator
                        .comparing((PublishedVersion published) -> !published.version().number().equals(base))
                        .thenComparing(published -> published.version().number(), Comparator.reverseOrder()))
                .map(published -> without(tools, published.version().tools()))
                .min(Comparator.comparingInt(List::size))
                .orElseGet(() -> without(tools, List.of()));
    }

    private static List<String> without(Collection<String> tools, Collection<String> known) {
        var missing = new TreeSet<>(tools);
        known.forEach(missing::remove);
        return List.copyOf(missing);
    }
}
