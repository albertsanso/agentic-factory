package dev.asf.agentexecution.core.application.startcanary;

import dev.asf.agentexecution.core.CanaryRejection;
import dev.asf.agentexecution.core.CanaryRule;
import dev.asf.agentexecution.core.ReleaseRule;
import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.CanaryRules;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import java.time.Clock;
import java.util.List;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Starts a canary of a version that {@link CanaryRule} allows, with the limits that hold now. */
public class StartCanaryCommandHandler extends DomainCommandHandler<StartCanaryCommand> {

    private final AgentCanaries canaries;
    private final CanaryRule rule;
    private final SandboxApi sandboxes;
    private final CanaryRules rules;
    private final Clock clock;

    public StartCanaryCommandHandler(
            AgentCanaries canaries, ReleaseRule rule, SandboxApi sandboxes, CanaryRules rules, Clock clock) {
        this.canaries = canaries;
        this.rule = new CanaryRule(canaries, rule);
        this.sandboxes = sandboxes;
        this.rules = rules;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(StartCanaryCommand command) {
        if (command.repositories().isEmpty()) {
            return refuse(new CanaryRejection.Invalid("repositories, at least one, is required"));
        }
        if (command.limitUsd() == null || command.limitUsd().signum() <= 0) {
            return refuse(new CanaryRejection.Invalid("limitUsd, an amount above 0, is required"));
        }
        return switch (rule.check(command.role(), command.version(), command.reason())) {
            case ReleaseRule.Answer.Refused(var reason) -> refuse(new CanaryRejection.Refused(reason));
            case ReleaseRule.Answer.ReasonNeeded(var reason) -> refuse(new CanaryRejection.Refused(reason));
            case ReleaseRule.Answer.Allowed allowed -> start(command, allowed);
        };
    }

    private DomainCommandResponse start(StartCanaryCommand command, ReleaseRule.Answer.Allowed allowed) {
        var role = command.role();
        List<String> configured;
        try {
            configured = sandboxes.repositories();
        } catch (SandboxException e) {
            return refuse(new CanaryRejection.Unavailable());
        }
        var unknown = command.repositories().stream()
                .filter(repository -> !configured.contains(repository))
                .toList();
        if (!unknown.isEmpty()) {
            return refuse(new CanaryRejection.Refused(
                    "These repositories are not configured: " + String.join(", ", unknown)));
        }
        var canary = AgentCanary.start(
                role, allowed.version(), command.repositories(), rules, command.limitUsd(), command.actor(),
                command.reason(), allowed.evaluated(), clock.instant());
        // Of two that start at once, the database takes one.
        return canaries.add(canary)
                ? DomainCommandResponse.successResponse(canary.id())
                : refuse(new CanaryRejection.Refused(CanaryRule.second(role, canaries.running(role))));
    }

    private static DomainCommandResponse refuse(CanaryRejection rejection) {
        return DomainCommandResponse.failResponse(rejection);
    }
}
