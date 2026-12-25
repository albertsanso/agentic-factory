package dev.asf.agentexecution.core.application.requestrun;

import dev.asf.agentexecution.core.domain.model.AgentPin;
import dev.asf.agentexecution.core.StageReports;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunStart;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.agentexecution.core.domain.model.TaskMerge;
import dev.asf.agentexecution.core.domain.port.TaskMergeRepository;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import dev.asf.agentexecution.core.domain.port.AgentPinRepository;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import java.util.Optional;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * The first run of a role in a work item gets the version of the canary that names its repository, or else the released
 * one, and so does every later run of it in that work item. A run of a task is pinned to the state that the work item has now, so that every attempt starts from
 * it whatever is merged meanwhile.
 */
public class RequestRunCommandHandler extends DomainCommandHandler<RequestRunCommand> {

    private final RunRepository repository;
    private final AgentPinRepository pins;
    private final ReleasedVersions releases;
    private final AgentCanaries canaries;
    private final StageReports reports;
    private final TaskMergeRepository merges;

    public RequestRunCommandHandler(
            RunRepository repository,
            AgentPinRepository pins,
            ReleasedVersions releases,
            AgentCanaries canaries,
            StageReports reports,
            TaskMergeRepository merges) {
        this.repository = repository;
        this.pins = pins;
        this.releases = releases;
        this.canaries = canaries;
        this.reports = reports;
        this.merges = merges;
    }

    @Override
    public DomainCommandResponse handle(RequestRunCommand command) {
        var task = command.task().planTask() == null
                ? command.task()
                : command.task().startingFrom(start(command));
        var pin = pins.find(task.workItemId(), task.agentRole())
                .or(() -> choose(task));
        if (pin.isEmpty()) {
            return DomainCommandResponse.failResponse(
                    "There is no released version of the agent role '%s'".formatted(task.agentRole()));
        }
        pins.pin(pin.get(), held -> repository.insertIfAbsent(Run.createNew(command.runId(), task, held.version())));
        return DomainCommandResponse.successResponse(command.runId());
    }

    /** A canary that ends before the pin is stored gives one more work item its version, which does no harm. */
    private Optional<AgentPin> choose(RunTask task) {
        var role = task.agentRole();
        return canaries.running(role)
                .filter(canary -> canary.covers(task.repository()))
                .map(canary -> new AgentPin(task.workItemId(), role, canary.version(), canary.id()))
                .or(() -> releases.latest(role)
                        .map(release -> new AgentPin(task.workItemId(), role, release.version())));
    }

    private RunStart start(RequestRunCommand command) {
        if (command.merge() == null) {
            return reports.startOfTask(command.task().workItemId());
        }
        var ours = merges.find(command.merge())
                .map(TaskMerge::ours)
                .orElseThrow(() -> new IllegalStateException("Merge " + command.merge() + " has no conflict"));
        return new RunStart(ours.baseCommit(), ours.changeSet(), ours.sha256(), command.merge());
    }
}
