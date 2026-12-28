package dev.asf.quality.adapter.api;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.api.CoverageSupport;
import dev.asf.quality.api.EndToEndSupport;
import dev.asf.quality.api.Criteria;
import dev.asf.quality.api.CriterionRecord;
import dev.asf.quality.api.FindingRecord;
import dev.asf.quality.api.Verdict;
import dev.asf.quality.api.VerificationApi;
import dev.asf.quality.api.VerificationRecord;
import dev.asf.quality.api.VerificationRecords;
import dev.asf.quality.core.VerificationDetails;
import dev.asf.quality.core.application.findcoveragesupport.FindCoverageSupportQuery;
import dev.asf.quality.core.application.findendtoendsupport.FindEndToEndSupportQuery;
import dev.asf.quality.core.application.findlatestverifications.FindLatestVerificationsQuery;
import dev.asf.quality.core.application.requestverification.RequestVerificationCommand;
import dev.asf.quality.core.application.withdrawverifications.WithdrawVerificationsCommand;
import dev.asf.quality.core.domain.model.Finding;
import dev.asf.quality.core.domain.model.VerificationStatus;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommand;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/**
 * Serves {@link VerificationApi}, {@link VerificationRecords} and {@link CoverageSupport} to other contexts in the
 * same process.
 */
public class VerificationAdapter implements VerificationApi, VerificationRecords, CoverageSupport, EndToEndSupport {

    private final CommandBus commands;
    private final QueryBus queries;

    public VerificationAdapter(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @Override
    public void request(UUID verificationId, WorkItemId workItemId, RunId runId, String stage, Criteria criteria) {
        push(new RequestVerificationCommand(
                verificationId,
                workItemId,
                runId,
                stage,
                new dev.asf.quality.core.domain.model.Criteria(
                        criteria.checks(), criteria.failOn(), criteria.minCoverage())));
    }

    @Override
    public void withdraw(WorkItemId workItemId) {
        push(new WithdrawVerificationsCommand(workItemId));
    }

    @Override
    public boolean measures(String repository) {
        DomainQueryResponse<Boolean> response = queries.push(new FindCoverageSupportQuery(repository));
        return response.getResponse();
    }

    @Override
    public List<VerificationRecord> latest(WorkItemId workItemId) {
        DomainQueryResponse<List<VerificationDetails>> response =
                queries.push(new FindLatestVerificationsQuery(workItemId));
        return response.getResponse().stream()
                .map(v -> new VerificationRecord(
                        v.stage(),
                        v.status() == VerificationStatus.PASSED ? Verdict.PASSED : Verdict.FAILED,
                        v.findings().stream().map(VerificationAdapter::record).toList(),
                        v.criteria().stream()
                                .map(c -> new CriterionRecord(c.name(), c.required(), c.measured(), c.met()))
                                .toList()))
                .toList();
    }

    private static FindingRecord record(Finding finding) {
        var accepted = finding.accepted();
        return new FindingRecord(
                finding.severity(),
                finding.category(),
                finding.path(),
                finding.line(),
                finding.problem(),
                accepted == null ? null : accepted.by(),
                accepted == null ? null : accepted.reason());
    }

    private void push(DomainCommand command) {
        var response = commands.push(command);
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
    }

    @Override
    public boolean testsEndToEnd(String repository) {
        DomainQueryResponse<Boolean> response = queries.push(new FindEndToEndSupportQuery(repository));
        return response.getResponse();
    }
}
