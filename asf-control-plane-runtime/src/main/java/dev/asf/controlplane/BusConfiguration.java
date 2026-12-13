package dev.asf.controlplane;

import dev.asf.agentexecution.core.ClaimRunCommandHandler;
import dev.asf.agentexecution.core.FindChangesQueryHandler;
import dev.asf.agentexecution.core.FindTokenGrantQueryHandler;
import dev.asf.agentexecution.core.FinishRunCommandHandler;
import dev.asf.agentexecution.core.OpenWorkspaceCommandHandler;
import dev.asf.agentexecution.core.RenewLeaseCommandHandler;
import dev.asf.agentexecution.core.RequestRunCommandHandler;
import dev.asf.agentexecution.core.RunRepository;
import dev.asf.agentexecution.core.SandboxCleaner;
import dev.asf.execution.api.SandboxApi;
import dev.asf.orchestrator.core.ChooseActionQueryHandler;
import dev.asf.orchestrator.core.WorkflowInterpreter;
import dev.asf.workmanagement.core.BlockWorkItemCommandHandler;
import dev.asf.workmanagement.core.CompleteWorkItemCommandHandler;
import dev.asf.workmanagement.core.EnterStageCommandHandler;
import dev.asf.workmanagement.core.FindWorkItemQueryHandler;
import dev.asf.workmanagement.core.SubmitIntentCommandHandler;
import dev.asf.workmanagement.core.WorkItemRepository;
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
            SandboxApi sandboxes,
            Clock clock,
            @Value("${asf.run-lease}") Duration lease,
            @Value("${asf.run-max-attempts}") int maxAttempts) {
        var cleaner = new SandboxCleaner(sandboxes);
        return new SynchronousCommandBus(List.of(
                new SubmitIntentCommandHandler(workItems, clock),
                new EnterStageCommandHandler(workItems),
                new CompleteWorkItemCommandHandler(workItems),
                new BlockWorkItemCommandHandler(workItems),
                new RequestRunCommandHandler(runs),
                new ClaimRunCommandHandler(runs, cleaner, clock, lease, maxAttempts),
                new RenewLeaseCommandHandler(runs, clock, lease),
                new OpenWorkspaceCommandHandler(runs),
                new FinishRunCommandHandler(runs, sandboxes, cleaner)));
    }

    @Bean
    QueryBus queryBus(WorkItemRepository workItems, RunRepository runs, Clock clock, WorkflowInterpreter interpreter) {
        return new SynchronousQueryBus(List.of(
                new FindWorkItemQueryHandler(workItems),
                new FindTokenGrantQueryHandler(runs, clock),
                new FindChangesQueryHandler(runs),
                new ChooseActionQueryHandler(interpreter)));
    }
}
