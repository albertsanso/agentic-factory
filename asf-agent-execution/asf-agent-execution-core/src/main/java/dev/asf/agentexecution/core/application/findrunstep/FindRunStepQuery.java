package dev.asf.agentexecution.core.application.findrunstep;

import dev.asf.agentexecution.core.RunTrace;
import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with the {@code StepContent} of one step, or fails if the run has no such step or the step has no content of
 * its own, as a context pack and a refused request. Whoever reads it records the read.
 */
public class FindRunStepQuery extends DomainQuery {

    private final RunId runId;
    private final RunTrace.Kind kind;
    private final String stepId;

    public FindRunStepQuery(RunId runId, RunTrace.Kind kind, String stepId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.runId = runId;
        this.kind = kind;
        this.stepId = stepId;
    }

    public RunId runId() {
        return runId;
    }

    public RunTrace.Kind kind() {
        return kind;
    }

    public String stepId() {
        return stepId;
    }
}
