package dev.asf.agentexecution.core.application.judgecanaries;

import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class JudgeCanariesCommandHandler extends DomainCommandHandler<JudgeCanariesCommand> {

    private static final Logger LOG = LoggerFactory.getLogger(JudgeCanariesCommandHandler.class);

    private final AgentCanaries canaries;
    private final Clock clock;

    public JudgeCanariesCommandHandler(AgentCanaries canaries, Clock clock) {
        this.canaries = canaries;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(JudgeCanariesCommand command) {
        for (var canary : canaries.running()) {
            // Stores nothing if a person or another sweep ended it meanwhile.
            if (canary.judge(canaries.figures(canary.id()), clock.instant()) && canaries.end(canary)) {
                LOG.warn(
                        "The canary of {}@{} fell back, new work gets the released version: {} is above its limit, {}",
                        canary.role(), canary.version(), canary.exceeded(), canary.figures());
            }
        }
        return DomainCommandResponse.successResponse(null);
    }
}
