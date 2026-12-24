package dev.asf.workmanagement.core.application.planiteration;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Begins to plan the next iteration, with the capacity that the project sets. Answers with its number, or fails with a {@code PlanningRefusal}. */
public class PlanIterationCommand extends DomainCommand {

    private final String project;
    private final String goal;
    private final String actor;

    public PlanIterationCommand(String project, String goal, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.goal = goal;
        this.actor = actor;
    }

    public String project() {
        return project;
    }

    public String goal() {
        return goal;
    }

    public String actor() {
        return actor;
    }
}
