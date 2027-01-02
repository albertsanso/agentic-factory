package dev.asf.operations.core;

import dev.asf.operations.core.domain.model.Runbook;
import dev.asf.operations.core.domain.model.RunbookAction;
import java.util.List;

/** A version of a runbook as people read it. {@code counts} says whether actions are offered from it. */
public record RunbookDetails(
        String name,
        String version,
        String repository,
        String digest,
        List<RunbookAction> actions,
        Runbook.Approval approval,
        boolean counts) {
}
