package dev.asf.changedelivery.core.application.findbranchchange;

import dev.asf.changedelivery.core.BranchChange;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import dev.asf.changedelivery.core.domain.port.Workspace;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindBranchChangeQueryHandler extends DomainQueryHandler<FindBranchChangeQuery, BranchChange> {

    private final ChangeSetRepository changeSets;
    private final DeliveryTargets targets;
    private final SourceHost host;
    private final Workspace workspace;

    public FindBranchChangeQueryHandler(
            ChangeSetRepository changeSets, DeliveryTargets targets, SourceHost host, Workspace workspace) {
        this.changeSets = changeSets;
        this.targets = targets;
        this.host = host;
        this.workspace = workspace;
    }

    @Override
    public DomainQueryResponse<BranchChange> handle(FindBranchChangeQuery query) {
        var changeSet = changeSets.find(query.workItemId())
                .filter(c -> c.number() != null && c.isFollowed() && c.head() != null)
                .orElse(null);
        var target = changeSet == null ? null : targets.find(changeSet.repository()).orElse(null);
        if (target == null) {
            return DomainQueryResponse.failResponse(null);
        }
        var repository = target.github();
        var head = changeSet.head();
        var credential = host.credential(repository);
        var baseBranch = host.pullRequest(credential, repository, changeSet.number()).baseBranch();
        var base = host.branchHead(credential, repository, baseBranch);
        var mergeBase = host.mergeBase(credential, repository, base, head);
        var imported = workspace.importBranch(credential, repository, head, base, mergeBase, false);
        return DomainQueryResponse.sucessResponse(new BranchChange(
                head, head.equals(changeSet.follow().deliveredHead()), imported.baseCommit(), imported.patch()));
    }
}
