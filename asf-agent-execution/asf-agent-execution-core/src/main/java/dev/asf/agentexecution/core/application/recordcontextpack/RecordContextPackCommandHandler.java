package dev.asf.agentexecution.core.application.recordcontextpack;

import dev.asf.agentexecution.core.domain.port.ContextPackRepository;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RecordContextPackCommandHandler extends DomainCommandHandler<RecordContextPackCommand> {

    private final RunRepository runs;
    private final ContextPackRepository packs;

    public RecordContextPackCommandHandler(RunRepository runs, ContextPackRepository packs) {
        this.runs = runs;
        this.packs = packs;
    }

    @Override
    public DomainCommandResponse handle(RecordContextPackCommand command) {
        var pack = command.pack();
        var held = runs.find(pack.runId()).filter(run -> run.isHeldBy(pack.attempt())).isPresent();
        if (!held) {
            return DomainCommandResponse.failResponse(
                    "Run %s is not in attempt %d".formatted(pack.runId(), pack.attempt()));
        }
        packs.add(pack);
        return DomainCommandResponse.successResponse(pack.runId());
    }
}
