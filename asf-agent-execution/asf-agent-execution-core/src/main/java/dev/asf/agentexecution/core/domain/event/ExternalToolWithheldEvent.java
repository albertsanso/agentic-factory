package dev.asf.agentexecution.core.domain.event;

import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** An approved tool changed. Other contexts see it as {@code ExternalToolWithheld}. */
public class ExternalToolWithheldEvent extends DomainEvent {

    private final String tool;
    private final String approvedDigest;
    private final String seenDigest;

    private ExternalToolWithheldEvent(String tool, String approvedDigest, String seenDigest) {
        super(ZonedDateTime.now(), tool);
        this.tool = tool;
        this.approvedDigest = approvedDigest;
        this.seenDigest = seenDigest;
    }

    public static ExternalToolWithheldEvent of(String tool, String approvedDigest, String seenDigest) {
        return new ExternalToolWithheldEvent(tool, approvedDigest, seenDigest);
    }

    public String tool() {
        return tool;
    }

    public String approvedDigest() {
        return approvedDigest;
    }

    public String seenDigest() {
        return seenDigest;
    }
}
