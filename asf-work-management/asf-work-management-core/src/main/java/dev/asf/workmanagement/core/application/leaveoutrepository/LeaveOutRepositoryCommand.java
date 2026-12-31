package dev.asf.workmanagement.core.application.leaveoutrepository;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Leaves a waiting repository out of a started campaign. */
public class LeaveOutRepositoryCommand extends DomainCommand {

    private final UUID campaign;
    private final long revision;
    private final String repository;
    private final String actor;

    public LeaveOutRepositoryCommand(UUID campaign, long revision, String repository, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.campaign = campaign;
        this.revision = revision;
        this.repository = repository;
        this.actor = actor;
    }

    public UUID campaign() {
        return campaign;
    }

    public long revision() {
        return revision;
    }

    public String repository() {
        return repository;
    }

    public String actor() {
        return actor;
    }
}
