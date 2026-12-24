package dev.asf.workmanagement.core.application.writerequirementversion;

import dev.asf.workmanagement.core.domain.model.RequirementContent;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Writes the next version after {@code basedOn}. Answers with the number of the latest version, or fails with a {@code PlanningRefusal}. */
public class WriteRequirementVersionCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final int basedOn;
    private final RequirementContent content;
    private final String actor;

    public WriteRequirementVersionCommand(
            String project,
            int number,
            int basedOn,
            RequirementContent content,
            String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.basedOn = basedOn;
        this.content = content;
        this.actor = actor;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public int basedOn() {
        return basedOn;
    }

    public RequirementContent content() {
        return content;
    }

    public String actor() {
        return actor;
    }
}
