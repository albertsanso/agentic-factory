package dev.asf.controlplane;

import dev.asf.agentexecution.api.DefectsFound;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.agentexecution.api.RunCompleted;
import dev.asf.agentexecution.api.RunFailed;
import dev.asf.orchestrator.core.WorkflowInterpreter;
import dev.asf.orchestrator.dbos.DeliveryWorkflow;
import dev.asf.orchestrator.dbos.WorkflowStarter;
import dev.asf.platform.messaging.Subscription;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.CompiledWorkflow.Rework;
import dev.asf.projectworkflow.api.CompiledWorkflow.Stage;
import dev.asf.workmanagement.api.IntentReceived;
import dev.asf.workmanagement.api.StageRequested;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemCancelled;
import dev.dbos.transact.DBOS;
import java.util.List;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class OrchestratorConfiguration {

    /** Stands in for the definitions that asf-project-workflow-core will compile. */
    @Bean
    WorkflowInterpreter workflowInterpreter() {
        return new WorkflowInterpreter(new CompiledWorkflow(
                "simple",
                "1.0.0",
                List.of(
                        new Stage("implement", "coder"),
                        new Stage("test", "tester", new Rework("implement", 3)))));
    }

    @Bean
    DeliveryWorkflow deliveryWorkflow(
            DBOS dbos, QueryBus queries, WorkItemApi workItems, RunApi runs) {
        return new DeliveryWorkflow(dbos, queries, workItems, runs);
    }

    @Bean
    WorkflowStarter workflowStarter(DBOS dbos, DeliveryWorkflow delivery) {
        return new WorkflowStarter(dbos, delivery);
    }

    @Bean
    Subscription<IntentReceived> onIntentReceived(WorkflowStarter starter) {
        return new Subscription<>(IntentReceived.class, starter::on);
    }

    @Bean
    Subscription<RunCompleted> onRunCompleted(WorkflowStarter starter) {
        return new Subscription<>(RunCompleted.class, starter::on);
    }

    @Bean
    Subscription<RunFailed> onRunFailed(WorkflowStarter starter) {
        return new Subscription<>(RunFailed.class, starter::on);
    }

    @Bean
    Subscription<DefectsFound> onDefectsFound(WorkflowStarter starter) {
        return new Subscription<>(DefectsFound.class, starter::on);
    }

    @Bean
    Subscription<StageRequested> onStageRequested(WorkflowStarter starter) {
        return new Subscription<>(StageRequested.class, starter::on);
    }

    @Bean
    Subscription<WorkItemCancelled> onWorkItemCancelled(WorkflowStarter starter) {
        return new Subscription<>(WorkItemCancelled.class, starter::on);
    }
}
