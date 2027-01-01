package dev.asf.controlplane;

import dev.asf.governance.api.MergeSamples;
import dev.asf.changedelivery.api.ChangesDeployed;
import dev.asf.changedelivery.api.ProductionDeployed;
import dev.asf.changedelivery.api.ReleaseDeployed;
import dev.asf.changedelivery.core.application.readdeployedwork.ReadDeployedWorkCommand;
import dev.asf.workmanagement.core.application.recorddeployment.RecordDeploymentCommand;
import dev.asf.agentexecution.api.RunCosts;
import dev.asf.execution.api.SandboxApi;
import dev.asf.governance.core.domain.model.BudgetAmounts;
import dev.asf.workmanagement.core.IterationEnds;
import dev.asf.workmanagement.core.IterationPlans;
import dev.asf.workmanagement.core.IterationReader;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.domain.port.WorkFigures;
import dev.asf.workmanagement.core.domain.port.WorkItemList;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.governance.api.GateRecords;
import dev.asf.governance.api.WorkHistory;
import dev.asf.quality.api.VerificationRecords;
import dev.asf.workmanagement.core.IterationClosing;
import dev.asf.workmanagement.core.IterationReports;
import dev.asf.workmanagement.core.ScopeChanges;
import dev.asf.agentexecution.api.ProposalEnded;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.workmanagement.core.Proposals;
import dev.asf.workmanagement.core.application.applyproposal.ApplyProposalCommand;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.platform.messaging.Subscription;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.api.WorkItemDone;
import dev.asf.workmanagement.core.ActiveIterations;
import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.EndedChanges;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.RequirementReader;
import dev.asf.workmanagement.core.RequirementRules;
import dev.asf.workmanagement.core.RequirementWorkStarter;
import dev.asf.workmanagement.core.application.recordcoverage.RecordCoverageCommand;
import dev.asf.workmanagement.core.application.startdueslices.StartDueSlicesCommand;
import dev.asf.workmanagement.core.domain.port.RequirementRepository;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.time.Clock;
import java.util.List;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommand;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

/** Requirements and their work. No workflow waits for any of it. */
@Configuration
class PlanningConfiguration {

    @Bean
    PlannedProjects plannedProjects(
            @Lazy Projects projects, @Lazy Workflows workflows, BudgetAmounts defaultBudgets) {
        return new PlannedProjects(projects, workflows, defaultBudgets.workItemUsd());
    }

    @Bean
    Backlogs backlogs(RequirementRepository requirements, IterationRepository iterations) {
        return new Backlogs(requirements, iterations);
    }

    @Bean
    RequirementRules requirementRules(PlannedProjects projects) {
        return new RequirementRules(projects);
    }

    @Bean
    RequirementWorkStarter requirementWorkStarter(
            WorkItemRepository workItems, Backlogs backlogs, PlannedProjects projects, Clock clock) {
        return new RequirementWorkStarter(workItems, backlogs, projects, clock);
    }

    @Bean
    RequirementReader requirementReader(
            PlannedProjects projects, RequirementWorkStarter starter, @Lazy ChangeDeliveryApi delivery) {
        return new RequirementReader(projects, starter, delivery);
    }

    @Bean
    IterationPlans iterationPlans(
            IterationRepository iterations, RequirementWorkStarter starter, SandboxApi sandboxes) {
        return new IterationPlans(iterations, starter, sandboxes);
    }

    @Bean
    IterationEnds iterationEnds(IterationRepository iterations, RequirementRepository requirements, Clock clock) {
        return new IterationEnds(iterations, requirements, clock);
    }

    @Bean
    ActiveIterations activeIterations(IterationRepository iterations, Backlogs backlogs) {
        return new ActiveIterations(iterations, backlogs);
    }

    /** For the figures of delivery, which cover all work and not only what was planned. */
    @Bean
    EndedChanges endedChanges(
            @Lazy Projects projects,
            @Lazy WorkHistory history,
            WorkFigures workItems,
            @Lazy GateRecords gates,
            @Lazy ChangeDeliveryApi delivery,
            @Lazy RunCosts costs,
            @Lazy MergeSamples samples) {
        return new EndedChanges(projects, history, workItems, gates, delivery, costs, samples);
    }

    @Bean
    IterationReports iterationReports(
            RequirementRepository requirements,
            IterationRepository iterations,
            @Lazy RunCosts costs,
            @Lazy VerificationRecords verifications,
            @Lazy StageResults results,
            @Lazy GateRecords gates,
            @Lazy ChangeDeliveryApi delivery,
            Clock clock) {
        return new IterationReports(requirements, iterations, costs, verifications, results, gates, delivery, clock);
    }

    @Bean
    IterationClosing iterationClosing(
            IterationRepository iterations,
            WorkItemRepository workItems,
            PlannedProjects projects,
            IterationReports reports,
            Clock clock) {
        return new IterationClosing(iterations, workItems, projects, reports, clock);
    }

    @Bean
    Proposals proposals(
            IterationRepository iterations,
            RequirementRepository requirements,
            @Lazy RunApi runs,
            @Lazy StageResults results,
            Clock clock) {
        return new Proposals(iterations, requirements, runs, results, clock);
    }

    /** A repeat finds a proposal that has ended, and changes nothing. */
    @Bean
    Subscription<ProposalEnded> onProposalEnded(CommandBus commands) {
        return new Subscription<>(ProposalEnded.class, (_, event) -> {
            var failure = event.outcome().equals("SUCCEEDED")
                    ? null
                    : event.reason() == null ? "The agent proposed nothing" : event.reason();
            var response = commands.push(new ApplyProposalCommand(event.proposalId(), failure));
            if (!response.isSuccess()) {
                throw new IllegalStateException(String.valueOf(response.getResponse()));
            }
        });
    }

    @Bean
    ScopeChanges scopeChanges(
            IterationRepository iterations,
            RequirementRepository requirements,
            WorkItemRepository workItems,
            IterationPlans plans,
            RequirementWorkStarter starter) {
        return new ScopeChanges(iterations, requirements, workItems, plans, starter);
    }

    @Bean
    IterationReader iterationReader(
            PlannedProjects projects,
            IterationRepository iterations,
            RequirementReader requirements,
            IterationPlans plans,
            IterationReports reports,
            ScopeChanges changes,
            @Lazy ChangeDeliveryApi delivery,
            WorkItemList workItems,
            @Lazy RunCosts costs) {
        return new IterationReader(projects, iterations, requirements, plans, reports, changes, delivery, workItems, costs);
    }

    @Bean
    IterationSweep iterationSweep(
            CommandBus commands, @Value("${asf.iterations.sweep-interval}") Duration interval) {
        if (!interval.isPositive()) {
            throw new IllegalArgumentException("asf.iterations.sweep-interval must be above zero: " + interval);
        }
        return new IterationSweep(commands);
    }

    /** A repeat changes nothing, as the first deployment of each work item is kept. */
    @Bean
    Subscription<ProductionDeployed> onProductionDeployed(CommandBus commands) {
        return new Subscription<>(ProductionDeployed.class, (_, event) ->
                commands.push(new ReadDeployedWorkCommand(event.deploymentId())));
    }

    @Bean
    Subscription<ChangesDeployed> onChangesDeployed(CommandBus commands) {
        return new Subscription<>(ChangesDeployed.class, (_, event) ->
                commands.push(new RecordDeploymentCommand(event.workItems(), null, event.deployedAt())));
    }

    @Bean
    Subscription<ReleaseDeployed> onReleaseDeployed(CommandBus commands) {
        return new Subscription<>(ReleaseDeployed.class, (_, event) -> {
            var response = commands.push(
                    new RecordDeploymentCommand(event.workItems(), event.version(), event.deployedAt()));
            if (!response.isSuccess()) {
                throw new IllegalStateException(String.valueOf(response.getResponse()));
            }
        });
    }

    /** Both can be repeated. What covers the criteria is recorded first, as nothing counts as done before. */
    @Bean
    Subscription<WorkItemDone> onWorkItemDone(CommandBus commands) {
        return new Subscription<>(WorkItemDone.class, (_, event) -> {
            for (var command : List.<DomainCommand>of(
                    new RecordCoverageCommand(event.workItemId()), new StartDueSlicesCommand(event.workItemId()))) {
                var response = commands.push(command);
                if (!response.isSuccess()) {
                    throw new IllegalStateException(String.valueOf(response.getResponse()));
                }
            }
        });
    }
}
