package dev.asf.workmanagement.core.application.submitscopechange;

import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.IterationPlans;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.ScopeChanges;
import dev.asf.workmanagement.core.domain.model.Commitment;
import dev.asf.workmanagement.core.domain.model.ScopeChange;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Without approvers in the workflow, it is applied at once. */
public class SubmitScopeChangeCommandHandler extends DomainCommandHandler<SubmitScopeChangeCommand> {

    private final IterationRepository iterations;
    private final PlanningTransactions transactions;
    private final PlannedProjects projects;
    private final Backlogs backlogs;
    private final IterationPlans plans;
    private final ScopeChanges changes;
    private final Clock clock;

    public SubmitScopeChangeCommandHandler(
            IterationRepository iterations,
            PlanningTransactions transactions,
            PlannedProjects projects,
            Backlogs backlogs,
            IterationPlans plans,
            ScopeChanges changes,
            Clock clock) {
        this.iterations = iterations;
        this.transactions = transactions;
        this.projects = projects;
        this.backlogs = backlogs;
        this.plans = plans;
        this.changes = changes;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(SubmitScopeChangeCommand command) {
        return PlanningRefusedException.answer(() -> {
            var project = projects.iterating(command.project());
            return transactions.inProject(command.project(), () -> {
                var iteration = plans.required(command.project(), command.number());
                var backlog = backlogs.of(command.project());
                var impact = changes.impact(
                        iteration, backlog, command.requirement(), command.to(), command.cancels());
                changes.requireAffected(impact, command.cancels());
                changes.requireApplicable(project, iteration, backlog, impact);
                if (!impact.digest().equals(command.digest())) {
                    throw PlanningRefusedException.conflict(
                            "The effect of the change is another one by now. Look at it again", null);
                }
                var known = iterations.changes(command.project(), command.number());
                known.stream()
                        .filter(other -> other.open() && other.requirement() == command.requirement())
                        .forEach(other -> {
                            other.replaced();
                            iterations.save(other);
                        });
                var change = ScopeChange.submit(
                        command.project(),
                        command.number(),
                        known.size() + 1,
                        command.requirement(),
                        iteration.commitment(command.requirement()).map(Commitment::version).orElse(null),
                        command.to(),
                        command.cancels(),
                        impact.digest(),
                        projects.changeApprovers(iteration.workflow()),
                        command.actor(),
                        clock.instant(),
                        projects.scopesNeedSignature(iteration.workflow()));
                iterations.save(change);
                if (change.approved()) {
                    changes.apply(project, iteration, backlog, change, command.actor());
                }
                return change.id();
            });
        });
    }
}
