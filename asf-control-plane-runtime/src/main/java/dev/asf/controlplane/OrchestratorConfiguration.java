package dev.asf.controlplane;

import dev.asf.agentexecution.api.DefectsFound;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.agentexecution.api.RunCompleted;
import dev.asf.agentexecution.api.RunFailed;
import dev.asf.governance.api.GateApi;
import dev.asf.governance.api.GateDecided;
import dev.asf.orchestrator.dbos.DeliveryWorkflow;
import dev.asf.orchestrator.dbos.WorkflowStarter;
import dev.asf.platform.messaging.Subscription;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.api.IntentReceived;
import dev.asf.workmanagement.api.StageRequested;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemCancelled;
import dev.dbos.transact.DBOS;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class OrchestratorConfiguration {

    @Bean
    DeliveryWorkflow deliveryWorkflow(
            DBOS dbos,
            QueryBus queries,
            WorkItemApi workItems,
            RunApi runs,
            Workflows workflows,
            GateApi gates) {
        return new DeliveryWorkflow(dbos, queries, workItems, runs, workflows, gates);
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
    Subscription<GateDecided> onGateDecided(WorkflowStarter starter) {
        return new Subscription<>(GateDecided.class, starter::on);
    }

    @Bean
    Subscription<WorkItemCancelled> onWorkItemCancelled(WorkflowStarter starter) {
        return new Subscription<>(WorkItemCancelled.class, starter::on);
    }
}
