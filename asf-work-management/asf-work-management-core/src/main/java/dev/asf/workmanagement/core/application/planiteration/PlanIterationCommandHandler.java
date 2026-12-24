package dev.asf.workmanagement.core.application.planiteration;

import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class PlanIterationCommandHandler extends DomainCommandHandler<PlanIterationCommand> {

    private final IterationRepository iterations;
    private final PlanningTransactions transactions;
    private final PlannedProjects projects;

    public PlanIterationCommandHandler(
            IterationRepository iterations,
            PlanningTransactions transactions,
            PlannedProjects projects) {
        this.iterations = iterations;
        this.transactions = transactions;
        this.projects = projects;
    }

    @Override
    public DomainCommandResponse handle(PlanIterationCommand command) {
        return PlanningRefusedException.answer(() -> {
            var project = projects.iterating(command.project());
            return transactions.inProject(command.project(), () -> {
                iterations.planned(command.project()).ifPresent(planned -> {
                    throw PlanningRefusedException.conflict(
                            "Iteration %d is planned already".formatted(planned.number()),
                            String.valueOf(planned.number()));
                });
                var iteration = Iteration.createNew(
                        command.project(),
                        iterations.nextIteration(command.project()),
                        command.goal(),
                        project.iterations().weeks(),
                        projects.capacity(project),
                        command.actor());
                iterations.save(iteration);
                return iteration.number();
            });
        });
    }
}
