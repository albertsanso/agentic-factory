package dev.asf.changedelivery.core.application.checkbranch;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Looks at the build of the watched base branch of a repository. */
public class CheckBranchCommand extends DomainCommand {

    private final String repository;

    public CheckBranchCommand(String repository) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.repository = repository;
    }

    public String repository() {
        return repository;
    }
}
