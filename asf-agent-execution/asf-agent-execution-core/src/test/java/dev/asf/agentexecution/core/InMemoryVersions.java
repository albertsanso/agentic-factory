package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.PublishedVersion;
import dev.asf.agentexecution.core.domain.model.VersionApproval;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.agentexecution.core.domain.port.PublishedVersions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** The published versions, in memory, with the refusal of a taken number. */
public class InMemoryVersions implements PublishedVersions {

    public final List<PublishedVersion> versions = new ArrayList<>();

    /** As from folders, without tools. */
    public static InMemoryVersions of(String role, String... numbers) {
        var versions = new InMemoryVersions();
        for (var number : numbers) {
            versions.folder(role, number);
        }
        return versions;
    }

    public InMemoryVersions folder(String role, String number, String... tools) {
        versions.add(published(role, number, VersionApproval.NOT_NEEDED, tools));
        return this;
    }

    public static PublishedVersion published(String role, String number, VersionApproval approval, String... tools) {
        var version = new AgentVersion(
                role, AgentVersionNumber.parse(number), "claude", "high", "You work.", List.of(tools), 500, List.of(),
                "hash");
        var portal = approval != VersionApproval.NOT_NEEDED;
        var decided = approval == VersionApproval.APPROVED || approval == VersionApproval.DECLINED;
        return PublishedVersion.createExisting(
                version, portal ? new AgentVersionNumber(1, 0, 0) : null, portal ? "ann" : null, Instant.EPOCH,
                portal ? "why" : null, approval, decided ? "bob" : null, decided ? Instant.EPOCH : null,
                approval == VersionApproval.DECLINED ? "no" : null);
    }

    /** The same versions, as the other port shows them. */
    public AgentVersionRepository repository() {
        return new AgentVersionRepository() {
            @Override
            public Optional<AgentVersion> find(String role, AgentVersionNumber number) {
                return InMemoryVersions.this.find(role, number).map(PublishedVersion::version);
            }

            @Override
            public void add(List<AgentVersion> added) {
                throw new AssertionError("Only folders publish this way");
            }

            @Override
            public List<AgentVersion> all() {
                return versions.stream().map(PublishedVersion::version).toList();
            }
        };
    }

    @Override
    public Optional<PublishedVersion> find(String role, AgentVersionNumber number) {
        return ofRole(role).stream().filter(one -> one.version().number().equals(number)).findFirst();
    }

    @Override
    public List<PublishedVersion> ofRole(String role) {
        return versions.stream()
                .filter(one -> one.version().role().equals(role))
                .sorted(Comparator.comparing(one -> one.version().number()))
                .toList();
    }

    @Override
    public List<PublishedVersion> all() {
        return List.copyOf(versions);
    }

    @Override
    public boolean add(PublishedVersion version) {
        return find(version.version().role(), version.version().number()).isEmpty() && versions.add(version);
    }

    /** The version that was read is the stored one, so it is decided here already. */
    @Override
    public boolean decide(PublishedVersion version) {
        return true;
    }
}
