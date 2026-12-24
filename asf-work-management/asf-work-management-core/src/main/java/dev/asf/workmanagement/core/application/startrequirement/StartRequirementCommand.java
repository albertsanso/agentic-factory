package dev.asf.workmanagement.core.application.startrequirement;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Starts the work of a version in continuous flow. Answers with the number of new work items, or fails with a {@code PlanningRefusal}. */
public class StartRequirementCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final int version;
    private final String actor;

    public StartRequirementCommand(String project, int number, int version, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.version = version;
        this.actor = actor;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public int version() {
        return version;
    }

    public String actor() {
        return actor;
    }
}
