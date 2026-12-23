package dev.asf.quality.core.application.starttrials;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Requests waiting trials, at most {@code parallelism} running at a time. */
public class StartTrialsCommand extends DomainCommand {

    private final int parallelism;

    public StartTrialsCommand(int parallelism) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.parallelism = parallelism;
    }

    public int parallelism() {
        return parallelism;
    }
}
