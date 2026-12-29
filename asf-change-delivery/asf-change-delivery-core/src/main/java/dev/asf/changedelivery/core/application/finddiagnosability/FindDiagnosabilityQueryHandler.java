package dev.asf.changedelivery.core.application.finddiagnosability;

import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.DiagnosabilityCheck;
import dev.asf.changedelivery.core.DiagnosabilityCheck.Kind;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.changedelivery.core.domain.port.Credential;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.DiagnosisRepository;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import dev.asf.changedelivery.core.domain.port.SourceHost.Check;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Asks the platform and the database, fetches no code and repeats nothing. */
public class FindDiagnosabilityQueryHandler extends DomainQueryHandler<FindDiagnosabilityQuery, DiagnosabilityCheck> {

    private static final System.Logger LOG = System.getLogger(FindDiagnosabilityQueryHandler.class.getName());

    private final DeliveryTargets targets;
    private final ChangeSetRepository changeSets;
    private final DiagnosisRepository diagnoses;
    private final SourceHost host;

    public FindDiagnosabilityQueryHandler(
            DeliveryTargets targets,
            ChangeSetRepository changeSets,
            DiagnosisRepository diagnoses,
            SourceHost host) {
        this.targets = targets;
        this.changeSets = changeSets;
        this.diagnoses = diagnoses;
        this.host = host;
    }

    @Override
    public DomainQueryResponse<DiagnosabilityCheck> handle(FindDiagnosabilityQuery query) {
        return DomainQueryResponse.sucessResponse(check(query.repository(), query.number()));
    }

    private DiagnosabilityCheck check(String repository, int number) {
        var target = targets.find(repository).orElse(null);
        if (target == null) {
            return refused(Kind.NOT_CONFIGURED,
                    "The repository '" + repository + "' is not configured for pull requests.");
        }
        try {
            var credential = host.credential(target.github());
            var pullRequest = host.pullRequest(credential, target.github(), number);
            if (pullRequest.headRepository() == null
                    || !pullRequest.headRepository().equalsIgnoreCase(target.github())) {
                return refused(Kind.FORK,
                        "Builds of pull requests from forks, or from a repository that is gone, are not diagnosed.");
            }
            if (!pullRequest.open()) {
                return refused(Kind.NOT_OPEN,
                        "Pull request " + number + " is " + (pullRequest.merged() ? "merged" : "closed") + ".");
            }
            if (ofTheFactory(target, number)) {
                return refused(Kind.OF_THE_FACTORY, "Pull request " + number
                        + " was opened by the factory, which follows its checks itself.");
            }
            var other = diagnoses.findInProgress(target.github(), number);
            if (other.isPresent()) {
                return refused(Kind.IN_PROGRESS, "The build of pull request " + number
                        + " is diagnosed already, by work item " + other.get() + ".");
            }
            var build = build(credential, target, pullRequest.head(), number);
            if (build != null) {
                return build;
            }
            return new DiagnosabilityCheck.Diagnosable(pullRequest.url(), pullRequest.head());
        } catch (DeliveryRefused refused) {
            return refused(Kind.NOT_FOUND, refused.getMessage());
        } catch (RuntimeException unavailable) {
            LOG.log(System.Logger.Level.WARNING, "Could not read pull request {0} of {1}: {2}", number,
                    target.github(), unavailable.getMessage());
            return new DiagnosabilityCheck.Unavailable();
        }
    }

    /** Why the build of the head cannot be diagnosed now, or null. */
    private DiagnosabilityCheck build(Credential credential, DeliveryTarget target, String head, int number) {
        var checks = host.checks(credential, target.github(), head).stream()
                .filter(check -> target.checks().isEmpty() || target.checks().contains(check.name()))
                .toList();
        var builds = host.builds(credential, target.github(), head);
        if (!checks.stream().allMatch(Check::completed) || builds.stream().anyMatch(b -> !b.completed())) {
            return refused(Kind.RUNNING, "The checks of pull request " + number
                    + " still run. Ask again when the build has ended.");
        }
        return checks.stream().noneMatch(Check::failed)
                ? refused(Kind.NOTHING_FAILED, "No check of the latest commit of pull request " + number + " failed.")
                : null;
    }

    private boolean ofTheFactory(DeliveryTarget target, int number) {
        return changeSets.repositoriesWithPullRequest(number).stream()
                .flatMap(name -> targets.find(name).stream())
                .anyMatch(other -> other.github().equalsIgnoreCase(target.github()));
    }

    private static DiagnosabilityCheck refused(Kind kind, String reason) {
        return new DiagnosabilityCheck.Refused(kind, reason);
    }
}
