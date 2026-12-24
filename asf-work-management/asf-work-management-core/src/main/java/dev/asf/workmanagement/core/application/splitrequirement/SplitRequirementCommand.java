package dev.asf.workmanagement.core.application.splitrequirement;

import dev.asf.workmanagement.core.domain.model.Slice;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Splits a version into work items. Fails with a {@code PlanningRefusal}, whose subject is the criterion or work item that it is about. */
public class SplitRequirementCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final int version;
    private final int revision;
    private final List<Slice> slices;
    private final String actor;

    public SplitRequirementCommand(
            String project,
            int number,
            int version,
            int revision,
            List<Slice> slices,
            String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.version = version;
        this.revision = revision;
        this.slices = slices;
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

    public int revision() {
        return revision;
    }

    public List<Slice> slices() {
        return slices;
    }

    public String actor() {
        return actor;
    }
}
