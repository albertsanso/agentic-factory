package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.RiskClaim;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.model.StageReport;
import java.util.List;
import java.util.Optional;

/** What the finished runs of a work item produced so far. {@code reports} holds one report per stage. */
public record StageResultsReport(
        Optional<RunChanges> changes, List<StageReport> reports, Optional<RiskClaim> claim) {}
