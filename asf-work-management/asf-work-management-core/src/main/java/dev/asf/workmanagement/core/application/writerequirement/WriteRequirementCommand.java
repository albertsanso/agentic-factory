package dev.asf.workmanagement.core.application.writerequirement;

import dev.asf.workmanagement.core.domain.model.RequirementContent;
import dev.asf.workmanagement.core.domain.model.RequirementLevel;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Writes the first version of a requirement. Answers with its number, or fails with a {@code PlanningRefusal}. */
public class WriteRequirementCommand extends DomainCommand {

    private final String project;
    private final RequirementLevel level;
    private final Integer parent;
    private final Integer priority;
    private final String owner;
    private final RequirementContent content;
    private final String actor;

    public WriteRequirementCommand(
            String project,
            RequirementLevel level,
            Integer parent,
            Integer priority,
            String owner,
            RequirementContent content,
            String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.level = level;
        this.parent = parent;
        this.priority = priority;
        this.owner = owner;
        this.content = content;
        this.actor = actor;
    }

    public String project() {
        return project;
    }

    public RequirementLevel level() {
        return level;
    }

    public Integer parent() {
        return parent;
    }

    public Integer priority() {
        return priority;
    }

    public String owner() {
        return owner;
    }

    public RequirementContent content() {
        return content;
    }

    public String actor() {
        return actor;
    }
}
