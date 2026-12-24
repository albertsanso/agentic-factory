package dev.asf.workmanagement.core.application.entertasks;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.PlannedTask;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Starts a pass through a stage with the tasks of a plan, or with those of them that are left. Answers with {@link
 * dev.asf.workmanagement.core.TaskRequests}. Repeating it starts nothing again. */
public class EnterTasksCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String stage;
    private final RunId pass;
    private final int maxParallel;
    private final RunId planRun;
    private final List<PlannedTask> tasks;

    public EnterTasksCommand(
            WorkItemId workItemId,
            String stage,
            RunId pass,
            int maxParallel,
            RunId planRun,
            List<PlannedTask> tasks) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.stage = stage;
        this.pass = pass;
        this.maxParallel = maxParallel;
        this.planRun = planRun;
        this.tasks = List.copyOf(tasks);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String stage() {
        return stage;
    }

    public RunId pass() {
        return pass;
    }

    public int maxParallel() {
        return maxParallel;
    }

    public RunId planRun() {
        return planRun;
    }

    public List<PlannedTask> tasks() {
        return tasks;
    }
}
