package dev.asf.projectworkflow.core;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowPublicationRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowText;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** Composes what operators and auditors read of the published versions that result in a change. */
public class WorkflowVersionReader {

    private final WorkflowCatalogue catalogue;
    private final WorkflowDefinitionRepository published;
    private final WorkflowPublicationRepository publications;
    private final ChoosableVersions versions;
    private final ProjectRepository projects;
    private final WorkflowText text;

    public WorkflowVersionReader(
            WorkflowCatalogue catalogue,
            WorkflowDefinitionRepository published,
            WorkflowPublicationRepository publications,
            ChoosableVersions versions,
            ProjectRepository projects,
            WorkflowText text) {
        this.catalogue = catalogue;
        this.published = published;
        this.publications = publications;
        this.versions = versions;
        this.projects = projects;
        this.text = text;
    }

    public Optional<WorkflowVersionDetails> find(WorkflowRef ref) {
        return published.find(ref).map(definition -> read(definition, projects.all()));
    }

    /**
     * The versions of the files, those from the portal, retired ones too, and those that a project still follows, by name
     * and the highest version first.
     */
    public List<WorkflowVersionDetails> all() {
        var all = projects.all();
        var refs = Stream.of(
                        catalogue.definitions().stream().map(WorkflowDefinition::ref),
                        publications.all().stream().map(publication -> publication.ref()),
                        all.stream().map(project -> project.settings().workflow()))
                .flatMap(stream -> stream)
                .distinct();
        Comparator<WorkflowDefinition> order = Comparator.comparing(definition -> definition.ref().name());
        return refs.flatMap(ref -> published.find(ref).stream())
                .filter(definition -> definition.result()
                        == dev.asf.projectworkflow.core.domain.model.WorkflowResult.CHANGE)
                .sorted(order.thenComparing((one, other) -> other.compareVersion(one)))
                .map(definition -> read(definition, all))
                .toList();
    }

    private WorkflowVersionDetails read(WorkflowDefinition definition, List<Project> all) {
        var ref = definition.ref();
        var description = versions.description(ref).orElse(null);
        return new WorkflowVersionDetails(
                definition,
                text.write(definition, description),
                description,
                publications.find(ref).orElse(null),
                versions.find(ref).isPresent() ? null : versions.refusal(ref).orElse(null),
                keys(all, project -> project.settings().workflow().equals(ref)),
                keys(all, project -> project.next() != null && project.next().ref().equals(ref)));
    }

    private static List<String> keys(List<Project> projects, Predicate<Project> matching) {
        return projects.stream().filter(matching).map(project -> project.key().value()).toList();
    }
}
