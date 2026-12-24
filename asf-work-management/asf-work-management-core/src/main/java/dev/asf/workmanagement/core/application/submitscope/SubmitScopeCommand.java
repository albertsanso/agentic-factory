package dev.asf.workmanagement.core.application.submitscope;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Asks for the approval of the scope of a plan that was read with {@code revision}. Fails with a {@code PlanningRefusal}. */
public class SubmitScopeCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final int revision;
    private final String actor;

    public SubmitScopeCommand(String project, int number, int revision, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.revision = revision;
        this.actor = actor;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public int revision() {
        return revision;
    }

    public String actor() {
        return actor;
    }
}
