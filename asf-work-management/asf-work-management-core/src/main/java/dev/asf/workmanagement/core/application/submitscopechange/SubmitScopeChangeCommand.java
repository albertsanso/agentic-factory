package dev.asf.workmanagement.core.application.submitscopechange;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Submits a change of the scope of an active iteration: {@code to} is the version to commit, or null to take the requirement out, and {@code cancels} what happens to each affected work item. {@code digest} names the analysis that the person read. Answers with its ID, or fails with a {@code PlanningRefusal}. */
public class SubmitScopeChangeCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final int requirement;
    private final Integer to;
    private final Map<WorkItemId, Boolean> cancels;
    private final String digest;
    private final String actor;

    public SubmitScopeChangeCommand(
            String project,
            int number,
            int requirement,
            Integer to,
            Map<WorkItemId, Boolean> cancels,
            String digest,
            String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.requirement = requirement;
        this.to = to;
        this.cancels = cancels;
        this.digest = digest;
        this.actor = actor;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public int requirement() {
        return requirement;
    }

    public Integer to() {
        return to;
    }

    public Map<WorkItemId, Boolean> cancels() {
        return cancels;
    }

    public String digest() {
        return digest;
    }

    public String actor() {
        return actor;
    }
}
