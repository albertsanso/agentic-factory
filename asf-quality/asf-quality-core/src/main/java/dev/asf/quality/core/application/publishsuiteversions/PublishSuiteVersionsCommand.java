package dev.asf.quality.core.application.publishsuiteversions;

import dev.asf.quality.core.domain.model.Suite;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Stores the suite versions that are new. Fails with a reason, having stored none, if a stored one changed. */
public class PublishSuiteVersionsCommand extends DomainCommand {

    private final List<Suite> suites;

    public PublishSuiteVersionsCommand(List<Suite> suites) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.suites = List.copyOf(suites);
    }

    public List<Suite> suites() {
        return suites;
    }
}
