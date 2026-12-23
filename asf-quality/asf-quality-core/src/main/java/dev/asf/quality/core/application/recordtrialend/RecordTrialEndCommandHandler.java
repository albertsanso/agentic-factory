package dev.asf.quality.core.application.recordtrialend;

import dev.asf.quality.core.domain.port.EvaluationRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Only marks the trial: a repeated event, or one of a run that no longer counts, changes nothing. */
public class RecordTrialEndCommandHandler extends DomainCommandHandler<RecordTrialEndCommand> {

    private final EvaluationRepository evaluations;

    public RecordTrialEndCommandHandler(EvaluationRepository evaluations) {
        this.evaluations = evaluations;
    }

    @Override
    public DomainCommandResponse handle(RecordTrialEndCommand command) {
        evaluations.findByRun(command.run()).ifPresent(id -> evaluations.update(id, evaluation ->
                evaluation.runEnded(
                        command.run(), command.failed(), command.agentFailure(), command.durationMillis())));
        return DomainCommandResponse.successResponse(command.run());
    }
}
