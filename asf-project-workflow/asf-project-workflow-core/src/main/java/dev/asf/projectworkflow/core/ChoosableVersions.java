package dev.asf.projectworkflow.core;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowPublication;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowPublicationRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The versions that projects can follow: those of the files, and those from the portal that were not retired and that
 * the configured agents still fit. A project keeps a version that can no longer be chosen.
 */
public class ChoosableVersions {

    private final WorkflowCatalogue catalogue;
    private final WorkflowDefinitionRepository published;
    private final WorkflowPublicationRepository publications;
    private final WorkflowDefinitionCheck check;

    public ChoosableVersions(
            WorkflowCatalogue catalogue,
            WorkflowDefinitionRepository published,
            WorkflowPublicationRepository publications,
            WorkflowDefinitionCheck check) {
        this.catalogue = catalogue;
        this.published = published;
        this.publications = publications;
        this.check = check;
    }

    public List<WorkflowDefinition> all() {
        var all = new ArrayList<>(catalogue.definitions());
        publications.all().stream()
                .filter(publication -> !publication.retired())
                .filter(publication -> catalogue.declared(publication.ref()).isEmpty())
                .flatMap(publication -> fitting(publication.ref()).stream())
                .forEach(all::add);
        return all;
    }

    /** Empty if this version cannot be chosen. */
    public Optional<WorkflowDefinition> find(WorkflowRef ref) {
        return catalogue.declared(ref).or(() -> publications.find(ref)
                .filter(publication -> !publication.retired())
                .flatMap(publication -> fitting(ref)));
    }

    /** Why a version that was published cannot be chosen; empty if it can, and for one that nobody published. */
    public Optional<String> refusal(WorkflowRef ref) {
        if (catalogue.declared(ref).isPresent()) {
            return Optional.empty();
        }
        var publication = publications.find(ref);
        if (publication.isEmpty()) {
            return published.find(ref).map(_ -> "The file of %s is gone".formatted(ref));
        }
        if (publication.get().retired()) {
            return Optional.of("%s was retired".formatted(ref));
        }
        return published.find(ref)
                .flatMap(check::problem)
                .map(problem -> "The configured agents no longer fit %s (%s)".formatted(ref, problem.message()));
    }

    /** What the file or the person who published it says about this version. */
    public Optional<WorkflowDescription> description(WorkflowRef ref) {
        return catalogue.description(ref).or(() -> publications.find(ref)
                .filter(publication -> publication.title() != null && publication.use() != null)
                .map(publication -> new WorkflowDescription(publication.title(), publication.use())));
    }

    /** Where the version came from: empty for one from a file. */
    public Optional<WorkflowPublication> publication(WorkflowRef ref) {
        return publications.find(ref);
    }

    /** The highest version of the same workflow that can be chosen, if it is a higher one than this. */
    public Optional<WorkflowRef> newer(WorkflowDefinition definition) {
        return all().stream()
                .filter(other -> other.ref().name().equals(definition.ref().name()))
                .max(WorkflowDefinition::compareVersion)
                .filter(highest -> highest.compareVersion(definition) > 0)
                .map(WorkflowDefinition::ref);
    }

    private Optional<WorkflowDefinition> fitting(WorkflowRef ref) {
        return published.find(ref).filter(definition -> check.problem(definition).isEmpty());
    }
}
