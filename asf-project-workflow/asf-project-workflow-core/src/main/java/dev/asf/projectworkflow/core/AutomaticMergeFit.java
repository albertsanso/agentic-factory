package dev.asf.projectworkflow.core;

import dev.asf.platform.kernel.QualityCheck;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowResult;
import java.util.ArrayList;
import java.util.List;

/**
 * The one rule about which workflow versions a change can be merged with without a person: its stages check for
 * secrets, unsafe code, dependencies and weakened tests, and from tier 1 on an agent that cannot change anything judges
 * after the last one that does.
 */
public final class AutomaticMergeFit {

    private static final List<QualityCheck> NEEDED =
            List.of(QualityCheck.SECRETS, QualityCheck.CODE, QualityCheck.DEPENDENCIES, QualityCheck.TESTS);

    private AutomaticMergeFit() {}

    /** What this version lacks for a change of {@code tier}, in words; empty if it fits. */
    public static List<String> lacking(WorkflowDefinition workflow, int tier, AgentRoles roles) {
        var lacking = new ArrayList<String>();
        if (workflow.result() != WorkflowResult.CHANGE) {
            lacking.add("%s results in no change".formatted(workflow.ref()));
            return lacking;
        }
        for (var check : NEEDED) {
            if (workflow.stages().stream()
                    .noneMatch(stage -> stage.exit() != null && stage.exit().checks().contains(check.label()))) {
                lacking.add("%s has no stage with the check '%s'".formatted(workflow.ref(), check.label()));
            }
        }
        var last = workflow.stages().getLast().agentRole();
        // A role that is not configured judges nothing.
        if (tier >= 1 && (!roles.all().contains(last) || roles.keeping().contains(last))) {
            lacking.add("%s has no stage after the last change whose agent only judges it".formatted(workflow.ref()));
        }
        return lacking;
    }
}
