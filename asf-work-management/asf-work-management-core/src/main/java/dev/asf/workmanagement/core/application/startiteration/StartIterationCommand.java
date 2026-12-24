package dev.asf.workmanagement.core.application.startiteration;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Starts an iteration with all its work, or nothing. Answers with the number of new work items, or fails with a {@code PlanningRefusal}. */
public class StartIterationCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final String actor;

    public StartIterationCommand(String project, int number, String actor) {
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
