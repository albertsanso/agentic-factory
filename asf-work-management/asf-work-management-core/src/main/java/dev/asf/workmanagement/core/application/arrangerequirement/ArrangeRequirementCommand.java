package dev.asf.workmanagement.core.application.arrangerequirement;

import dev.asf.workmanagement.core.RequirementArrangement;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Changes priority, owner and place in an epic of a requirement that was read with {@code revision}. Fails with a {@code PlanningRefusal}. */
public class ArrangeRequirementCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final int revision;
    private final RequirementArrangement arrangement;
    private final String actor;

    public ArrangeRequirementCommand(
            String project,
            int number,
            int revision,
            RequirementArrangement arrangement,
            String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.revision = revision;
        this.arrangement = arrangement;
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

    public RequirementArrangement arrangement() {
        return arrangement;
    }

    public String actor() {
        return actor;
    }
}
