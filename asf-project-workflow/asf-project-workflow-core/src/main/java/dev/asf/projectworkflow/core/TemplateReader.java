package dev.asf.projectworkflow.core;

import dev.asf.governance.api.ActivePolicy;
import dev.asf.governance.api.PolicyDemands.RiskClass;
import dev.asf.projectworkflow.core.WorkflowTemplates.Template;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowResult;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Compares the versions that projects can choose. Everything shown follows from the definitions and the policy. */
public class TemplateReader {

    private final ChoosableVersions versions;
    private final ActivePolicy policy;

    public TemplateReader(ChoosableVersions versions, ActivePolicy policy) {
        this.versions = versions;
        this.policy = policy;
    }

    /** For a class, or for none if it is null. Empty if the active policy does not define the class. */
    public Optional<WorkflowTemplates> read(String className) {
        var demands = policy.demands();
        var riskClass = className == null ? null : demands.riskClass(className).orElse(null);
        if (className != null && riskClass == null) {
            return Optional.empty();
        }
        return Optional.of(new WorkflowTemplates(
                demands,
                versions.all().stream()
                        .filter(definition -> definition.result() == WorkflowResult.CHANGE)
                        .sorted(Comparator.comparing((WorkflowDefinition definition) -> definition.ref().name())
                                .thenComparing(Comparator.comparing(
                                        definition -> definition, (one, other) -> other.compareVersion(one))))
                        .map(definition -> new Template(
                                definition,
                                versions.description(definition.ref()).orElse(null),
                                ProjectFloor.approvals(demands, riskClass, definition),
                                unfit(riskClass, definition),
                                versions.publication(definition.ref()).isPresent()))
                        .toList()));
    }

    private static List<String> unfit(RiskClass riskClass, WorkflowDefinition definition) {
        return riskClass == null ? List.of() : ProjectFloor.lacking(riskClass, definition);
    }
}
