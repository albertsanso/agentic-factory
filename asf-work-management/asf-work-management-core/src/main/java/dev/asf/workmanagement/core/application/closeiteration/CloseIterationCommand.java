package dev.asf.workmanagement.core.application.closeiteration;

import dev.asf.workmanagement.core.IterationReport.Decision;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Closes an iteration in review, with a decision about each unfinished requirement, and stores its report. Fails with a {@code PlanningRefusal}. */
public class CloseIterationCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final Map<Integer, Decision> decisions;
    private final String actor;

    public CloseIterationCommand(String project, int number, Map<Integer, Decision> decisions, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.decisions = decisions;
        this.actor = actor;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public Map<Integer, Decision> decisions() {
        return decisions;
    }

    public String actor() {
        return actor;
    }
}
