package dev.asf.workmanagement.core.application.changeiteration;

import dev.asf.workmanagement.core.domain.model.Capacity;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Replaces a plan that was read with {@code revision}. {@code chosen} has the version of each requirement. Fails with a {@code PlanningRefusal}. */
public class ChangeIterationCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final int revision;
    private final String goal;
    private final int weeks;
    private final Capacity capacity;
    private final Map<Integer, Integer> chosen;
    private final String actor;

    public ChangeIterationCommand(
            String project,
            int number,
            int revision,
            String goal,
            int weeks,
            Capacity capacity,
            Map<Integer, Integer> chosen,
            String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.revision = revision;
        this.goal = goal;
        this.weeks = weeks;
        this.capacity = capacity;
        this.chosen = chosen;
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

    public String goal() {
        return goal;
    }

    public int weeks() {
        return weeks;
    }

    public Capacity capacity() {
        return capacity;
    }

    public Map<Integer, Integer> chosen() {
        return chosen;
    }

    public String actor() {
        return actor;
    }
}
