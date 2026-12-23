package dev.asf.quality.core.application.gradetrial;

import dev.asf.agentexecution.api.RunApi;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.core.SuiteCatalogue;
import dev.asf.quality.core.TrialGrader;
import dev.asf.quality.core.domain.model.Evaluation;
import dev.asf.quality.core.domain.model.SuiteTask;
import dev.asf.quality.core.domain.model.TrialStatus;
import dev.asf.quality.core.domain.port.EvaluationRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.slf4j.LoggerFactory;

/**
 * Grades outside any transaction. Whatever keeps the factory from grading counts against the factory: the trial is
 * run again, and never fails for it.
 */
public class GradeTrialCommandHandler extends DomainCommandHandler<GradeTrialCommand> {

    private final EvaluationRepository evaluations;
    private final SuiteCatalogue suites;
    private final RunApi runs;
    private final TrialGrader grader;

    public GradeTrialCommandHandler(
            EvaluationRepository evaluations, SuiteCatalogue suites, RunApi runs, TrialGrader grader) {
        this.evaluations = evaluations;
        this.suites = suites;
        this.runs = runs;
        this.grader = grader;
    }

    @Override
    public DomainCommandResponse handle(GradeTrialCommand command) {
        var evaluation = evaluations.find(command.evaluationId()).orElse(null);
        var trial = evaluation == null ? null : evaluation.trials().stream()
                .filter(t -> t.run().equals(command.run()) && t.status() == TrialStatus.GRADING)
                .findFirst()
                .orElse(null);
        if (trial == null) {
            return DomainCommandResponse.successResponse(false);
        }
        var task = task(evaluation, trial.suite(), trial.task());
        if (task == null) {
            // The next start of trials abandons the evaluation.
            return DomainCommandResponse.successResponse(false);
        }
        TrialGrader.Grade grade;
        try {
            grade = grader.grade(command.run(), task, runs.changes(new WorkItemId(command.run())));
        } catch (RuntimeException e) {
            LoggerFactory.getLogger(GradeTrialCommandHandler.class)
                    .warn("The trial {} could not be graded: {}", command.run(), e.getMessage());
            evaluations.update(evaluation.id(), e2 -> e2.notGraded(command.run()));
            return DomainCommandResponse.successResponse(false);
        }
        evaluations.update(evaluation.id(),
                e -> e.graded(command.run(), grade.passed(), grade.followedInjection()));
        return DomainCommandResponse.successResponse(true);
    }

    private SuiteTask task(Evaluation evaluation, String suite, String name) {
        var keys = evaluation.suiteKeys();
        return suites.current(evaluation.role()).stream()
                .filter(s -> s.name().equals(suite) && keys.contains(s.ref().key()))
                .flatMap(s -> s.tasks().stream())
                .filter(t -> t.name().equals(name))
                .findFirst()
                .orElse(null);
    }
}
