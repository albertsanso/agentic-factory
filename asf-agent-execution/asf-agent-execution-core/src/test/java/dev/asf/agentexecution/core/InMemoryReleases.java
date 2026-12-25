package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.AgentRelease;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** The releases, in memory, with the refusal of a second release that follows the same one. */
public class InMemoryReleases implements ReleasedVersions {

    public final List<AgentRelease> releases = new ArrayList<>();

    @Override
    public Optional<AgentRelease> latest(String role) {
        var history = history(role);
        return history.isEmpty() ? Optional.empty() : Optional.of(history.getLast());
    }

    @Override
    public List<AgentRelease> history(String role) {
        return releases.stream().filter(release -> release.role().equals(role)).toList();
    }

    @Override
    public boolean add(AgentRelease release) {
        if (history(release.role()).stream().anyMatch(other -> other.sequence() == release.sequence())) {
            return false;
        }
        releases.add(release);
        return true;
    }

    /** The canary that was read is the stored one, so it has ended already. */
    @Override
    public boolean add(AgentRelease release, AgentCanary canary) {
        return add(release);
    }
}
