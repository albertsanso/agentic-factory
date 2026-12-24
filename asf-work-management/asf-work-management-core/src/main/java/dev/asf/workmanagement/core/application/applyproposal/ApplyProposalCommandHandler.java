package dev.asf.workmanagement.core.application.applyproposal;

import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.Proposals;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Applied to the plan as it is now: only what the factory chose is replaced. */
public class ApplyProposalCommandHandler extends DomainCommandHandler<ApplyProposalCommand> {

    private final IterationRepository iterations;
    private final PlanningTransactions transactions;
    private final Backlogs backlogs;
    private final Proposals proposals;

    public ApplyProposalCommandHandler(
            IterationRepository iterations,
            PlanningTransactions transactions,
            Backlogs backlogs,
            Proposals proposals) {
        this.iterations = iterations;
        this.transactions = transactions;
        this.backlogs = backlogs;
        this.proposals = proposals;
    }

    @Override
    public DomainCommandResponse handle(ApplyProposalCommand command) {
        return PlanningRefusedException.answer(() -> iterations
                .findProposal(command.proposalId())
                .map(found -> transactions.inProject(found.project(), () -> {
                    // Read again under the lock.
                    var proposal = iterations.findProposal(command.proposalId()).orElseThrow();
                    if (proposal.running()) {
                        proposals.end(proposal, backlogs.of(found.project()), command.failure());
                    }
                    return found.iteration();
                }))
                .orElse(0));
    }
}
