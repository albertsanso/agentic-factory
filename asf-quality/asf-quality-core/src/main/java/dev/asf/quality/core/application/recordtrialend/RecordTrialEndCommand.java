package dev.asf.quality.core.application.recordtrialend;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** The run of a trial ended. A repeat changes nothing. */
public class RecordTrialEndCommand extends DomainCommand {

    private final UUID run;
    private final boolean failed;
    private final boolean agentFailure;
    private final long durationMillis;

    public RecordTrialEndCommand(UUID run, boolean failed, boolean agentFailure, long durationMillis) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.run = run;
        this.failed = failed;
        this.agentFailure = agentFailure;
        this.durationMillis = durationMillis;
    }

    public UUID run() {
        return run;
    }

    public boolean failed() {
        return failed;
    }

    public boolean agentFailure() {
        return agentFailure;
    }

    public long durationMillis() {
        return durationMillis;
    }
}
