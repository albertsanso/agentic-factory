package dev.asf.workmanagement.core.application.enditeration;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Moves an active iteration into review before its time is over. Fails with a {@code PlanningRefusal}. */
public class EndIterationCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final String actor;

    public EndIterationCommand(String project, int number, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.actor = actor;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public String actor() {
        return actor;
    }
}
