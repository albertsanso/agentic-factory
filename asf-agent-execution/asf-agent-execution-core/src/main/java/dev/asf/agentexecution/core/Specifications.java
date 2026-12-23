package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.ProducedType;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.knowledge.api.StoredArtifact;
import dev.asf.platform.kernel.WorkItemId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The specifications of a work item with the coverage of their criteria, read from the artifact store. */
public class Specifications {

    private static final List<String> TYPES =
            Stream.concat(Stream.of(ArtifactNames.SPECIFICATION), ArtifactNames.REPORTS.stream()).toList();

    private static final ProducedType CRITERIA_REPORT =
            new ProducedType(ArtifactNames.REPORT, ArtifactNames.CRITERIA_REPORT_VERSION);

    private final ArtifactStore artifacts;
    private final AgentVersionRepository agents;

    public Specifications(ArtifactStore artifacts, AgentVersionRepository agents) {
        this.artifacts = artifacts;
        this.agents = agents;
    }

    /** Every version, oldest first. */
    public List<SpecificationDetails> of(WorkItemId workItemId) {
        var versions = new ArrayList<SpecificationDetails>();
        StoredArtifact specification = null;
        // Only a report that was written for a version can speak about it: a later one may use the same IDs.
        StoredArtifact tested = null;
        Set<String> testers = null;
        for (var artifact : artifacts.all(workItemId, TYPES)) {
            if (artifact.record().type().equals(ArtifactNames.SPECIFICATION)) {
                if (specification != null) {
                    versions.add(version(versions.size() + 1, specification, tested));
                }
                specification = artifact;
                tested = null;
            } else if (specification != null) {
                testers = testers == null ? testers() : testers;
                if (reportsOnCriteria(artifact) || testers.contains(role(artifact))) {
                    tested = artifact;
                }
            }
        }
        if (specification != null) {
            versions.add(version(versions.size() + 1, specification, tested));
        }
        return List.copyOf(versions);
    }

    private static SpecificationDetails version(int number, StoredArtifact specification, StoredArtifact tested) {
        var record = specification.record();
        var content = ArtifactContents.specification(specification.content());
        return new SpecificationDetails(
                number,
                record.stage(),
                role(specification),
                record.runId(),
                record.createdAt(),
                record.sha256(),
                content,
                tested == null
                        ? null
                        : CriteriaCoverage.of(
                                content.criteria(),
                                role(tested),
                                reportsOnCriteria(tested)
                                        ? ArtifactContents.criteria(tested.content())
                                        : List.of()));
    }

    /**
     * The roles of which some version reports on criteria. A work item may keep an older version of such a role, which
     * tests as well but says nothing about them.
     */
    private Set<String> testers() {
        return agents.all().stream()
                .filter(version -> version.produces().equals(CRITERIA_REPORT))
                .map(AgentVersion::role)
                .collect(Collectors.toUnmodifiableSet());
    }

    private static boolean reportsOnCriteria(StoredArtifact artifact) {
        return artifact.record().type().equals(ArtifactNames.REPORT)
                && artifact.record().schemaVersion().equals(ArtifactNames.CRITERIA_REPORT_VERSION);
    }

    private static String role(StoredArtifact artifact) {
        return artifact.record().attributes().getOrDefault(StageReports.AGENT_ROLE, "");
    }
}
