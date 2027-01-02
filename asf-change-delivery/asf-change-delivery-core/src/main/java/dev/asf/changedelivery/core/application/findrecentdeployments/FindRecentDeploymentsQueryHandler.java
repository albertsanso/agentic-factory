package dev.asf.changedelivery.core.application.findrecentdeployments;

import dev.asf.changedelivery.core.DeployedChange;
import dev.asf.changedelivery.core.CommittedWork;
import dev.asf.changedelivery.core.domain.model.Deployment;
import dev.asf.changedelivery.core.domain.model.ReleaseContents;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.DeploymentRepository;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindRecentDeploymentsQueryHandler
        extends DomainQueryHandler<FindRecentDeploymentsQuery, List<DeployedChange>> {

    private static final int DEPLOYMENTS = 10;
    private static final int COMMITS = 30;

    private final DeploymentRepository deployments;
    private final ChangeSetRepository changeSets;
    private final DeliveryTargets targets;
    private final SourceHost host;

    public FindRecentDeploymentsQueryHandler(
            DeploymentRepository deployments,
            ChangeSetRepository changeSets,
            DeliveryTargets targets,
            SourceHost host) {
        this.deployments = deployments;
        this.changeSets = changeSets;
        this.targets = targets;
        this.host = host;
    }

    @Override
    public DomainQueryResponse<List<DeployedChange>> handle(FindRecentDeploymentsQuery query) {
        var target = targets.find(query.repository()).orElse(null);
        if (target == null || target.production() == null) {
            return DomainQueryResponse.sucessResponse(List.of());
        }
        var latest = deployments
                .latest(query.repository(), target.production(), query.until(), DEPLOYMENTS)
                .stream()
                .filter(deployment -> deployment.commit() != null)
                .toList();
        var recent = latest.stream().filter(one -> !one.at().isBefore(query.since())).toList();
        var shown = recent.isEmpty() ? latest.stream().limit(1).toList() : recent;
        return DomainQueryResponse.sucessResponse(shown.stream().map(this::read).toList());
    }

    /** What cannot be asked of the platform is left empty: an incident does not wait for it. */
    private DeployedChange read(Deployment deployment) {
        var previous = deployments.before(deployment).map(Deployment::commit).orElse(null);
        var empty = new DeployedChange(deployment.commit(), previous, deployment.at(), List.of(), List.of());
        if (previous == null || previous.equals(deployment.commit())) {
            return empty;
        }
        try {
            var target = targets.find(deployment.repository()).orElseThrow();
            var credential = host.credential(target.github());
            var base = target.base() != null ? target.base() : host.defaultBranch(credential, target.github());
            var comparison = host.compare(credential, target.github(), previous, deployment.commit());
            if (!comparison.descends()) {
                return empty;
            }
            var items = new CommittedWork(changeSets, host)
                    .of(deployment.repository(), target.github(), credential, base, deployment.commit(), comparison)
                    .work()
                    .stream()
                    .map(ReleaseContents.Work::workItemId)
                    .toList();
            var commits = ReleaseContents.firstParents(deployment.commit(), comparison).stream()
                    .limit(COMMITS)
                    .map(commit -> new DeployedChange.Commit(commit.sha(), commit.subject()))
                    .toList();
            return new DeployedChange(deployment.commit(), previous, deployment.at(), items, commits);
        } catch (RuntimeException e) {
            return empty;
        }
    }
}
