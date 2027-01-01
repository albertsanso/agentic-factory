package dev.asf.issuetracking.core;

import dev.asf.issuetracking.core.domain.model.RefusalReason;
import java.util.List;

/** What a look at the issues of a repository did: how much work it started, and the labels that it refused. */
public record IssueRound(int started, List<RefusalReason> refused) {

    public IssueRound {
        refused = List.copyOf(refused);
    }
}
