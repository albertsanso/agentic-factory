package dev.asf.projectworkflow.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.Exit;
import dev.asf.projectworkflow.core.domain.model.Rework;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AutomaticMergeFitTest {

    private static final AgentRoles ROLES =
            new AgentRoles(Set.of("coder", "reviewer"), Set.of("coder"), Set.of(), Set.of());

    private static final List<String> ALL = List.of("secrets", "code", "dependencies", "tests");

    @Test
    void aVersionWithEveryCheckAndAStageThatOnlyJudgesFitsBothTiers() {
        var fitting = workflow(ALL, "reviewer");

        assertEquals(List.of(), AutomaticMergeFit.lacking(fitting, 0, ROLES));
        assertEquals(List.of(), AutomaticMergeFit.lacking(fitting, 1, ROLES));
    }

    @Test
    void eachMissingCheckIsNamed() {
        for (var missing : ALL) {
            var checks = ALL.stream().filter(check -> !check.equals(missing)).toList();

            assertEquals(
                    List.of("any@1.0.0 has no stage with the check '%s'".formatted(missing)),
                    AutomaticMergeFit.lacking(workflow(checks, "reviewer"), 0, ROLES));
        }
    }

    @Test
    void tierOneNeedsAnAgentThatOnlyJudgesAfterTheLastChange() {
        for (var last : List.of("coder", "unknown")) {
            var workflow = workflow(ALL, last);

            assertEquals(List.of(), AutomaticMergeFit.lacking(workflow, 0, ROLES));
            assertEquals(
                    List.of("any@1.0.0 has no stage after the last change whose agent only judges it"),
                    AutomaticMergeFit.lacking(workflow, 1, ROLES));
        }
    }

    private static WorkflowDefinition workflow(List<String> checks, String lastRole) {
        return new WorkflowDefinition(
                new WorkflowRef("any", "1.0.0"),
                List.of(
                        new Stage("implement", "coder"),
                        new Stage("review", lastRole, new Rework("implement", 1), null,
                                new Exit(checks, "high", null))));
    }
}
