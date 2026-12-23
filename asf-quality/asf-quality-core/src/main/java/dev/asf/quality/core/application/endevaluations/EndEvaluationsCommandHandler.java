package dev.asf.quality.core.application.endevaluations;

import dev.asf.agentexecution.api.RunCosts;
import dev.asf.quality.core.EvaluationResults;
import dev.asf.quality.core.domain.port.EvaluationRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class EndEvaluationsCommandHandler extends DomainCommandHandler<EndEvaluationsCommand> {

    private final EvaluationRepository evaluations;
    private final RunCosts costs;
    private final Clock clock;

    public EndEvaluationsCommandHandler(EvaluationRepository evaluations, RunCosts costs, Clock clock) {
        this.evaluations = evaluations;
        this.costs = costs;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(EndEvaluationsCommand command) {
        int ended = 0;
        for (var evaluation : evaluations.running()) {
            var reached = EvaluationResults.cost(evaluation.trials(), costs).compareTo(evaluation.limitUsd()) >= 0;
            if (evaluations.update(evaluation.id(), e -> e.endIfDone(reached, clock.instant()))) {
                ended++;
            }
        }
        return DomainCommandResponse.successResponse(ended);
    }
}
