package dev.asf.controlplane;

import dev.asf.agentexecution.core.SandboxCleaner;
import dev.asf.agentexecution.core.application.cancelruns.CancelRunsCommandHandler;
import dev.asf.agentexecution.core.application.claimrun.ClaimRunCommandHandler;
import dev.asf.agentexecution.core.application.findchanges.FindChangesQueryHandler;
import dev.asf.agentexecution.core.application.findtokengrant.FindTokenGrantQueryHandler;
import dev.asf.agentexecution.core.application.findusage.FindUsageQueryHandler;
import dev.asf.agentexecution.core.application.finishrun.FinishRunCommandHandler;
import dev.asf.agentexecution.core.application.openworkspace.OpenWorkspaceCommandHandler;
import dev.asf.agentexecution.core.application.recordmodelcall.RecordModelCallCommandHandler;
import dev.asf.agentexecution.core.application.renewlease.RenewLeaseCommandHandler;
import dev.asf.agentexecution.core.application.requestrun.RequestRunCommandHandler;
import dev.asf.agentexecution.core.domain.port.ModelCallRepository;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.execution.api.SandboxApi;
import dev.asf.orchestrator.core.WorkflowInterpreter;
import dev.asf.orchestrator.core.application.chooseaction.ChooseActionQueryHandler;
import dev.asf.orchestrator.core.application.composeinstructions.ComposeInstructionsQueryHandler;
import dev.asf.workmanagement.core.application.answerworkitem.AnswerWorkItemCommandHandler;
import dev.asf.workmanagement.core.application.blockworkitem.BlockWorkItemCommandHandler;
import dev.asf.workmanagement.core.application.cancelworkitem.CancelWorkItemCommandHandler;
import dev.asf.workmanagement.core.application.completeworkitem.CompleteWorkItemCommandHandler;
import dev.asf.workmanagement.core.application.enterstage.EnterStageCommandHandler;
import dev.asf.workmanagement.core.application.findrepositories.FindRepositoriesQueryHandler;
import dev.asf.workmanagement.core.application.findworkitem.FindWorkItemQueryHandler;
import dev.asf.workmanagement.core.application.pauseworkitem.PauseWorkItemCommandHandler;
import dev.asf.workmanagement.core.application.resumeworkitem.ResumeWorkItemCommandHandler;
import dev.asf.workmanagement.core.application.retryworkitem.RetryWorkItemCommandHandler;
import dev.asf.workmanagement.core.application.rework.ReworkCommandHandler;
import dev.asf.workmanagement.core.application.submitintent.SubmitIntentCommandHandler;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.SynchronousCommandBus;
import org.albertsanso.commons.query.QueryBus;
import org.albertsanso.commons.query.SynchronousQueryBus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Registers every handler of the contexts in this process. A message without a handler here fails when pushed. */
@Configuration
class BusConfiguration {

    @Bean
    CommandBus commandBus(
            WorkItemRepository workItems,
            RunRepository runs,
            ModelCallRepository modelCalls,
            SandboxApi sandboxes,
            Clock clock,
            @Value("${asf.run-lease}") Duration lease,
            @Value("${asf.run-max-attempts}") int maxAttempts) {
        var cleaner = new SandboxCleaner(sandboxes);
        return new SynchronousCommandBus(List.of(
                new SubmitIntentCommandHandler(workItems, sandboxes, clock),
                new EnterStageCommandHandler(workItems),
                new ReworkCommandHandler(workItems),
                new CompleteWorkItemCommandHandler(workItems),
                new BlockWorkItemCommandHandler(workItems),
                new RetryWorkItemCommandHandler(workItems),
                new AnswerWorkItemCommandHandler(workItems),
                new CancelWorkItemCommandHandler(workItems),
                new PauseWorkItemCommandHandler(workItems),
                new ResumeWorkItemCommandHandler(workItems),
                new CancelRunsCommandHandler(runs, cleaner),
                new RequestRunCommandHandler(runs),
                new ClaimRunCommandHandler(runs, cleaner, clock, lease, maxAttempts),
                new RenewLeaseCommandHandler(runs, clock, lease),
                new OpenWorkspaceCommandHandler(runs),
                new RecordModelCallCommandHandler(runs, modelCalls),
                new FinishRunCommandHandler(runs, sandboxes, cleaner)));
    }

    @Bean
    QueryBus queryBus(
            WorkItemRepository workItems,
            RunRepository runs,
            ModelCallRepository modelCalls,
            SandboxApi sandboxes,
            Clock clock,
            WorkflowInterpreter interpreter) {
        return new SynchronousQueryBus(List.of(
                new FindWorkItemQueryHandler(workItems),
                new FindRepositoriesQueryHandler(sandboxes),
                new FindTokenGrantQueryHandler(runs, clock),
                new FindChangesQueryHandler(runs),
                new FindUsageQueryHandler(modelCalls),
                new ChooseActionQueryHandler(interpreter),
                new ComposeInstructionsQueryHandler()));
    }
}
