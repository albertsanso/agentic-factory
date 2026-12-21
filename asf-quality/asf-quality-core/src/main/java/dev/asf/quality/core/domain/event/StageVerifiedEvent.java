package dev.asf.quality.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.core.domain.model.VerificationStatus;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** A verification ended with a result. */
public class StageVerifiedEvent extends DomainEvent {

    private final UUID verificationId;
    private final WorkItemId workItemId;
    private final RunId runId;
    private final String stage;
    private final VerificationStatus result;
    private final String text;

    private StageVerifiedEvent(
            UUID verificationId,
            WorkItemId workItemId,
            RunId runId,
            String stage,
            VerificationStatus result,
            String text) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.verificationId = verificationId;
        this.workItemId = workItemId;
        this.runId = runId;
        this.stage = stage;
        this.result = result;
        this.text = text;
    }

    public static StageVerifiedEvent of(
            UUID verificationId,
            WorkItemId workItemId,
            RunId runId,
            String stage,
            VerificationStatus result,
            String text) {
        return new StageVerifiedEvent(verificationId, workItemId, runId, stage, result, text);
    }

    public UUID verificationId() {
        return verificationId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public RunId runId() {
        return runId;
    }

    public String stage() {
        return stage;
    }

    /** {@code PASSED}, {@code FAILED} or {@code BROKEN}. */
    public VerificationStatus result() {
        return result;
    }

    public String text() {
        return text;
    }
}
