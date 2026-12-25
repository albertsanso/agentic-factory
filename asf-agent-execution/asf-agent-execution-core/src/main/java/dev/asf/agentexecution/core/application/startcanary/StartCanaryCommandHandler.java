package dev.asf.agentexecution.core.application.startcanary;

import dev.asf.agentexecution.core.CanaryRejection;
import dev.asf.agentexecution.core.ReleaseRule;
import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.CanaryRules;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Starts a canary of a version that {@link ReleaseRule} would let a person release, with the limits that hold now. */
public class StartCanaryCommandHandler extends DomainCommandHandler<StartCanaryCommand> {

    private final AgentCanaries canaries;
    private final ReleaseRule rule;
    private final SandboxApi sandboxes;
    private final CanaryRules rules;
    private final Clock clock;

    public StartCanaryCommandHandler(
            AgentCanaries canaries, ReleaseRule rule, SandboxApi sandboxes, CanaryRules rules, Clock clock) {
        this.canaries = canaries;
        this.rule = rule;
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
            case ReleaseRule.Answer.Allowed allowed -> start(command, allowed);
        };
    }

    private DomainCommandResponse start(StartCanaryCommand command, ReleaseRule.Answer.Allowed allowed) {
        var role = command.role();
        if (allowed.version().equals(allowed.inUse().version())) {
            return refuse(new CanaryRejection.Refused(
                    "%s@%s is the released version: all new work gets it".formatted(role, allowed.version())));
        }
        var running = canaries.running(role);
        if (running.isPresent()) {
            return refuse(second(role, running));
        }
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
                : refuse(second(role, canaries.running(role)));
    }

    private static CanaryRejection second(String role, Optional<AgentCanary> running) {
        return new CanaryRejection.Refused("The role %s has a running canary already%s".formatted(
                role,
                running.map(canary -> ": %s@%s (%s)".formatted(role, canary.version(), canary.id()))
                        .orElse("")));
    }

    private static DomainCommandResponse refuse(CanaryRejection rejection) {
        return DomainCommandResponse.failResponse(rejection);
    }
}
