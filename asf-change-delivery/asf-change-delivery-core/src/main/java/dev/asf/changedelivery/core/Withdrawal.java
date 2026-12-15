package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.changedelivery.core.domain.port.Credential;
import dev.asf.changedelivery.core.domain.port.SourceHost;

/** Takes a delivery back from the platform: closes the pull request and, if only the factory wrote it, the branch. */
public final class Withdrawal {

    private Withdrawal() {}

    /**
     * Closes the pull request. The branch goes with it unless it holds a commit that people pushed: it is read
     * again from the platform now, because they may have added to it since the factory last looked.
     */
    public static void withdraw(SourceHost host, Credential credential, String repository, ChangeSet changeSet) {
        var deleteBranch = true;
        if (changeSet.number() != null) {
            var factory = changeSet.follow().factoryCommits();
            deleteBranch = host.commits(credential, repository, changeSet.number()).stream()
                    .allMatch(commit -> factory.contains(commit.sha()));
        }
        host.withdraw(credential, repository, changeSet.branch(), deleteBranch);
    }
}
