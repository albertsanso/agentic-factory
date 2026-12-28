package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.agentexecution.core.AgentCatalogue;
import dev.asf.governance.api.PolicyDemands;
import dev.asf.orchestrator.core.application.walkworkflow.WalkWorkflowQueryHandler;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.AgentRoles;
import dev.asf.projectworkflow.core.DeclaredWorkflow;
import dev.asf.projectworkflow.core.ProjectFloor;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowResult;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import org.albertsanso.commons.query.SynchronousQueryBus;
import org.junit.jupiter.api.Test;

/** Nothing that ships with the factory is found wanting by the check that drafts must pass. */
class ShippedWorkflowsWalkTest {

    @Test
    void everyShippedVersionPassesForEachClassThatCanChooseIt() throws IOException {
        var priced = new HashSet<>(PricedModelsFile.read(Path.of("../config/model-prices.yaml")));
        priced.add("claude");
        var agents = new AgentCatalogue(AgentFiles.read(Path.of("../config/agents")), priced);
        var bus = new SynchronousQueryBus(java.util.List.of(new WalkWorkflowQueryHandler()));
        var walks = new OrchestratorWalks(bus, new AgentRoles(agents.roles(), agents.rolesThatKeepChanges()));
        var policy = PolicyFiles.read(Path.of("../config/policies")).stream()
                .max((one, other) -> one.version().toString().compareTo(other.version().toString()))
                .orElseThrow();
        var demands = new PolicyDemands(policy.version().toString(), policy.approvals(), java.util.List.of(),
                java.util.List.of());

        var walked = 0;
        for (var file : WorkflowFiles.read(Path.of("../config/workflows"))) {
            var definition = definition(file);
            if (definition.result() != WorkflowResult.CHANGE) {
                continue;
            }
            for (var declared : policy.classes()) {
                var riskClass = new PolicyDemands.RiskClass(
                        declared.name(), declared.approvals(), declared.specification(), declared.checks());
                if (!ProjectFloor.lacking(riskClass, definition).isEmpty()) {
                    continue;
                }
                var walk = walks.walk(definition, ProjectFloor.demands(demands, riskClass));

                assertThat(walk.violations()).as("%s for %s", definition.ref(), declared.name()).isEmpty();
                walked++;
            }
        }
        assertThat(walked).isPositive();
    }

    private static WorkflowDefinition definition(DeclaredWorkflow declared) {
        return new WorkflowDefinition(
                new WorkflowRef(declared.name(), declared.version()),
                declared.stages(),
                declared.result() == null ? WorkflowResult.CHANGE : WorkflowResult.of(declared.result()).orElseThrow(),
                declared.feedbackTo(),
                declared.iterations());
    }
}
