package dev.asf.quality.core.application.requestevaluation;

import dev.asf.agentexecution.api.AgentReleases;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.quality.core.EvaluationRejection;
import dev.asf.quality.core.EvaluationResults;
import dev.asf.quality.core.SuiteCatalogue;
import dev.asf.quality.core.domain.model.Evaluation;
import dev.asf.quality.core.domain.model.EvaluationStatus;
import dev.asf.quality.core.domain.model.Suite;
import dev.asf.quality.core.domain.port.EvaluationRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * A request for a version starts one evaluation for it and, if the released version has no complete one on the same
 * suite versions, one for that too. A running one is returned as it is, and an incomplete one is continued.
 */
public class RequestEvaluationCommandHandler extends DomainCommandHandler<RequestEvaluationCommand> {

    private final EvaluationRepository evaluations;
    private final SuiteCatalogue suites;
    private final AgentReleases releases;
    private final SandboxApi sandboxes;
    private final Clock clock;

    public RequestEvaluationCommandHandler(
            EvaluationRepository evaluations,
            SuiteCatalogue suites,
            AgentReleases releases,
            SandboxApi sandboxes,
            Clock clock) {
        this.evaluations = evaluations;
        this.suites = suites;
        this.releases = releases;
        this.sandboxes = sandboxes;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(RequestEvaluationCommand command) {
        var role = command.role();
        var version = command.version();
        if (command.limitUsd() == null || command.limitUsd().signum() <= 0) {
            return refuse(new EvaluationRejection.Invalid("limitUsd, an amount above 0, is required"));
        }
        if (!releases.published(role, version)) {
            return refuse(new EvaluationRejection.Refused(
                    "There is no published version %s@%s".formatted(role, version)));
        }
        var current = suites.current(role);
        if (current.isEmpty()) {
            return refuse(new EvaluationRejection.Refused("The role %s has no suite".formatted(role)));
        }
        List<String> configured;
        try {
            configured = sandboxes.repositories();
        } catch (SandboxException e) {
            return refuse(new EvaluationRejection.Unavailable());
        }
        var missing = current.stream()
                .flatMap(suite -> suite.tasks().stream())
                .map(task -> task.repository())
                .filter(repository -> !configured.contains(repository))
                .distinct()
                .sorted()
                .toList();
        if (!missing.isEmpty()) {
            return refuse(new EvaluationRejection.Refused("The repositories of the suites are not configured: "
                    + String.join(", ", missing)));
        }
        var released = releases.released(role);
        var ids = evaluations.exclusively(role, () -> {
            var started = new ArrayList<UUID>();
            started.add(evaluate(command, version, current));
            released.filter(inUse -> !inUse.equals(version))
                    .filter(inUse -> EvaluationResults.latestComplete(
                                    evaluations.ofRole(role), inUse, keys(current))
                            .isEmpty())
                    .ifPresent(inUse -> started.add(evaluate(command, inUse, current)));
            return started;
        });
        return DomainCommandResponse.successResponse(ids);
    }

    private UUID evaluate(RequestEvaluationCommand command, String version, List<Suite> current) {
        var latest = evaluations.ofRole(command.role()).stream()
                .filter(e -> e.version().equals(version) && e.suiteKeys().equals(keys(current)))
                .reduce((first, second) -> second);
        if (latest.isPresent() && latest.get().status() == EvaluationStatus.RUNNING) {
            return latest.get().id();
        }
        if (latest.isPresent() && latest.get().status() == EvaluationStatus.INCOMPLETE) {
            var id = latest.get().id();
            evaluations.update(id, e -> e.continueWith(command.limitUsd(), command.actor()));
            return id;
        }
        var evaluation = Evaluation.createNew(
                command.role(), version, current, command.limitUsd(), command.actor(), clock.instant());
        evaluations.add(evaluation);
        return evaluation.id();
    }

    private static java.util.Set<String> keys(List<Suite> current) {
        return current.stream().map(suite -> suite.ref().key()).collect(Collectors.toSet());
    }

    private static DomainCommandResponse refuse(EvaluationRejection rejection) {
        return DomainCommandResponse.failResponse(rejection);
    }
}
