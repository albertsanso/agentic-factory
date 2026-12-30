package dev.asf.workmanagement.core.application.decidescopechange;

import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.IterationPlans;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.ScopeChanges;
import dev.asf.workmanagement.core.domain.model.ScopeDecision;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** The analysis is made again: a change whose work has moved on is not applied. */
public class DecideScopeChangeCommandHandler extends DomainCommandHandler<DecideScopeChangeCommand> {

    private final IterationRepository iterations;
    private final PlanningTransactions transactions;
    private final PlannedProjects projects;
    private final Backlogs backlogs;
    private final IterationPlans plans;
    private final ScopeChanges changes;
    private final Clock clock;

    public DecideScopeChangeCommandHandler(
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
    public DomainCommandResponse handle(DecideScopeChangeCommand command) {
        return PlanningRefusedException.answer(() -> {
            var project = projects.iterating(command.project());
            return transactions.inProject(command.project(), () -> {
                var iteration = plans.required(command.project(), command.number());
                var change = iterations.changes(command.project(), command.number()).stream()
                        .filter(one -> one.id() == command.id())
                        .findFirst()
                        .orElseThrow(() -> PlanningRefusedException.unknown(
                                "The iteration has no change %d".formatted(command.id())));
                projects.requireRole(command.actor(), command.role(), command.project());
                var backlog = backlogs.of(command.project());
                var decision = new ScopeDecision(
                        command.role(),
                        command.actor(),
                        command.approved(),
                        command.comment(),
                        clock.instant(),
                        command.approved() && command.signed()
                                ? "I approve this change of the scope as " + command.role()
                                : null);
                if (!command.approved()) {
                    change.decide(command.digest(), command.digest(), decision);
                    iterations.save(change);
                    return change.id();
                }
                var impact = changes.impact(
                        iteration, backlog, change.requirement(), change.to(), change.cancels());
                change.decide(command.digest(), impact.digest(), decision);
                if (change.approved()) {
                    changes.requireApplicable(project, iteration, backlog, impact);
                    changes.apply(project, iteration, backlog, change, command.actor());
                } else {
                    iterations.save(change);
                }
                return change.id();
            });
        });
    }
}
