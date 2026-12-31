package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.ProducedType;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.knowledge.api.StoredArtifact;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.BriefView;
import dev.asf.workmanagement.api.WorkItemApi;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The specifications of a work item with the coverage of their criteria, read from the artifact store. For work that
 * starts from the brief of its campaign the brief is version 1, written by no run and in no stage, so that every stage
 * is told that it is approved; what an agent writes later follows it.
 */
public class Specifications {

    private static final List<String> TYPES =
            Stream.concat(Stream.of(ArtifactNames.SPECIFICATION), ArtifactNames.REPORTS.stream()).toList();

    private static final ProducedType CRITERIA_REPORT =
            new ProducedType(ArtifactNames.REPORT, ArtifactNames.CRITERIA_REPORT_VERSION);

    private final ArtifactStore artifacts;
    private final AgentVersionRepository agents;
    private final WorkItemApi workItems;

    public Specifications(ArtifactStore artifacts, AgentVersionRepository agents, WorkItemApi workItems) {
        this.artifacts = artifacts;
        this.agents = agents;
        this.workItems = workItems;
    }

    /** One version before what was tested against it is known. */
    private record Written(
            String stage,
            String agentRole,
            RunId runId,
            Instant createdAt,
            String sha256,
            SpecificationDetails.Content content) {

        static Written of(StoredArtifact specification) {
            var record = specification.record();
            return new Written(
                    record.stage(),
                    role(specification),
                    record.runId(),
                    record.createdAt(),
                    record.sha256(),
                    ArtifactContents.specification(specification.content()));
        }

        static Written of(BriefView brief) {
            return new Written(
                    null,
                    "",
                    null,
                    brief.approvedAt(),
                    brief.sha256(),
                    new SpecificationDetails.Content(
                            brief.title() + "\n\n" + brief.instructions(),
                            brief.criteria().stream()
                                    .map(c -> new SpecificationDetails.Criterion(c.id(), c.text()))
                                    .toList(),
                            List.of(),
                            List.of(),
                            ""));
        }
    }

    /** Every version, oldest first. */
    public List<SpecificationDetails> of(WorkItemId workItemId) {
        var versions = new ArrayList<SpecificationDetails>();
        var current = workItems.brief(workItemId)
                .filter(BriefView::fromBrief)
                .map(Written::of)
                .orElse(null);
        // Only a report that was written for a version can speak about it: a later one may use the same IDs.
        StoredArtifact tested = null;
        Set<String> testers = null;
        for (var artifact : artifacts.all(workItemId, TYPES)) {
            if (artifact.record().type().equals(ArtifactNames.SPECIFICATION)) {
                if (current != null) {
                    versions.add(version(versions.size() + 1, current, tested));
                }
                current = Written.of(artifact);
                tested = null;
            } else if (current != null) {
                testers = testers == null ? testers() : testers;
                if (reportsOnCriteria(artifact) || testers.contains(role(artifact))) {
                    tested = artifact;
                }
            }
        }
        if (current != null) {
            versions.add(version(versions.size() + 1, current, tested));
        }
        return List.copyOf(versions);
    }

    private static SpecificationDetails version(int number, Written written, StoredArtifact tested) {
        return new SpecificationDetails(
                number,
                written.stage(),
                written.agentRole(),
                written.runId(),
                written.createdAt(),
                written.sha256(),
                written.content(),
                tested == null
                        ? null
                        : CriteriaCoverage.of(
                                written.content().criteria(),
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
