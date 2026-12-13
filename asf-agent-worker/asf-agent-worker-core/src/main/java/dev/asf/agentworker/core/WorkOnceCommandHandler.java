package dev.asf.agentworker.core;

import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class WorkOnceCommandHandler extends DomainCommandHandler<WorkOnceCommand> {

    private final RunWorker worker;

    public WorkOnceCommandHandler(RunWorker worker) {
        this.worker = worker;
    }

    @Override
    public DomainCommandResponse handle(WorkOnceCommand command) {
        try {
            return DomainCommandResponse.successResponse(worker.workOnce());
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return DomainCommandResponse.failResponse("Interrupted");
        }
    }
}
