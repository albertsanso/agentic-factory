package dev.asf.workmanagement.core.application.requestproposal;

import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.IterationPlans;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.Proposals;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** People can go on with the plan while the agent works. */
public class RequestProposalCommandHandler extends DomainCommandHandler<RequestProposalCommand> {

    private final IterationRepository iterations;
    private final PlanningTransactions transactions;
    private final PlannedProjects projects;
    private final Backlogs backlogs;
    private final IterationPlans plans;
    private final Proposals proposals;

    public RequestProposalCommandHandler(
            IterationRepository iterations,
            PlanningTransactions transactions,
            PlannedProjects projects,
            Backlogs backlogs,
            IterationPlans plans,
            Proposals proposals) {
        this.iterations = iterations;
        this.transactions = transactions;
        this.projects = projects;
        this.backlogs = backlogs;
        this.plans = plans;
        this.proposals = proposals;
    }

    @Override
    public DomainCommandResponse handle(RequestProposalCommand command) {
        return PlanningRefusedException.answer(() -> {
            projects.iterating(command.project());
            return transactions.inProject(command.project(), () -> {
                var iteration = plans.required(command.project(), command.number());
                iterations.proposals(command.project(), command.number()).stream()
                        .filter(proposal -> proposal.running())
                        .findFirst()
                        .ifPresent(running -> {
                            throw PlanningRefusedException.conflict("An agent plans this iteration already", null);
                        });
                proposals.request(iteration, backlogs.of(command.project()), command.actor());
                return command.number();
            });
        });
    }
}
