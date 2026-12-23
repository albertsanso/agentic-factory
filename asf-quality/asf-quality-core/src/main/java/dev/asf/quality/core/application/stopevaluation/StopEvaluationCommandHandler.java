package dev.asf.quality.core.application.stopevaluation;

import dev.asf.agentexecution.api.RunApi;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.core.EvaluationRejection;
import dev.asf.quality.core.domain.model.TrialStatus;
import dev.asf.quality.core.domain.port.EvaluationRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class StopEvaluationCommandHandler extends DomainCommandHandler<StopEvaluationCommand> {

    private final EvaluationRepository evaluations;
    private final RunApi runs;
    private final Clock clock;

    public StopEvaluationCommandHandler(EvaluationRepository evaluations, RunApi runs, Clock clock) {
        this.evaluations = evaluations;
        this.runs = runs;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(StopEvaluationCommand command) {
        if (evaluations.find(command.evaluationId()).isEmpty()) {
            return DomainCommandResponse.failResponse(new EvaluationRejection.NotFound());
        }
        // Named before the stop replaces them. A waiting one may have a run already.
        var cancelled = new ArrayList<UUID>();
        var stopped = evaluations.update(command.evaluationId(), evaluation -> {
            evaluation.trials().stream()
                    .filter(t -> t.status() == TrialStatus.RUNNING || t.status() == TrialStatus.WAITING)
                    .forEach(t -> cancelled.add(t.run()));
            return evaluation.stop(clock.instant());
        });
        if (!stopped) {
            return DomainCommandResponse.failResponse(
                    new EvaluationRejection.Refused("The evaluation does not run"));
        }
        cancelled.forEach(run -> runs.cancel(new WorkItemId(run)));
        return DomainCommandResponse.successResponse(command.evaluationId());
    }
}
