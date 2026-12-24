package dev.asf.workmanagement.core.application.endoverdueiterations;

import dev.asf.workmanagement.core.IterationEnds;
import dev.asf.workmanagement.core.domain.model.IterationStatus;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class EndOverdueIterationsCommandHandler extends DomainCommandHandler<EndOverdueIterationsCommand> {

    private final IterationRepository iterations;
    private final IterationEnds ends;
    private final PlanningTransactions transactions;
    private final Clock clock;

    public EndOverdueIterationsCommandHandler(
            IterationRepository iterations,
            IterationEnds ends,
            PlanningTransactions transactions,
            Clock clock) {
        this.iterations = iterations;
        this.ends = ends;
        this.transactions = transactions;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(EndOverdueIterationsCommand command) {
        var overdue = iterations.overdue(clock.instant());
        for (var found : overdue) {
            transactions.inProject(found.project(), () -> {
                // Read again: a person may have ended it since.
                iterations.findIteration(found.project(), found.number())
                        .filter(iteration -> iteration.status() == IterationStatus.ACTIVE)
                        .ifPresent(iteration -> ends.end(iteration, null));
                return null;
            });
        }
        return DomainCommandResponse.successResponse(overdue.size());
    }
}
