package dev.asf.agentexecution.adapter.api;

import dev.asf.agentexecution.api.IncidentReport;
import dev.asf.agentexecution.core.IncidentReportDetails;
import dev.asf.agentexecution.core.application.findincidentreport.FindIncidentReportQuery;
import dev.asf.agentexecution.api.AgentReport;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.Plan;
import dev.asf.agentexecution.api.RiskClaim;
import dev.asf.agentexecution.api.Specification;
import dev.asf.agentexecution.api.StageOutput;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.agentexecution.core.DiagnosisDetails;
import dev.asf.agentexecution.core.application.finddiagnosis.FindDiagnosisQuery;
import dev.asf.agentexecution.api.Diagnosis;
import dev.asf.agentexecution.core.PlanDetails;
import dev.asf.agentexecution.core.ReportDetails;
import dev.asf.agentexecution.api.ReleaseNotes;
import dev.asf.agentexecution.api.ScopeProposal;
import dev.asf.agentexecution.core.ReleaseNotesDetails;
import dev.asf.agentexecution.core.application.findreleasenotes.FindReleaseNotesQuery;
import dev.asf.agentexecution.core.ScopeProposalDetails;
import dev.asf.agentexecution.core.application.findplan.FindPlanQuery;
import dev.asf.agentexecution.core.application.findscopeproposal.FindScopeProposalQuery;
import dev.asf.agentexecution.core.SpecificationDetails;
import dev.asf.agentexecution.core.StageResultsReport;
import dev.asf.agentexecution.core.application.findspecifications.FindSpecificationsQuery;
import dev.asf.agentexecution.core.application.findagentreports.FindAgentReportsQuery;
import dev.asf.agentexecution.core.application.findimportedchanges.FindImportedChangesQuery;
import dev.asf.agentexecution.core.application.findpreviouschanges.FindPreviousChangesQuery;
import dev.asf.agentexecution.core.application.findstageresults.FindStageResultsQuery;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.platform.kernel.RunId;
import java.util.List;
import java.util.Optional;
import dev.asf.platform.kernel.WorkItemId;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link StageResults} to other contexts in the same process. */
public class StageResultsAdapter implements StageResults {

    private final QueryBus queries;

    public StageResultsAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public Optional<CodeChange> previousChange(WorkItemId workItemId, String stage, RunId current) {
        DomainQueryResponse<RunChanges> response =
                queries.push(new FindPreviousChangesQuery(workItemId, stage, current));
        return Optional.ofNullable(response.getResponse())
                .map(changes -> new CodeChange(changes.baseCommit(), changes.patch(), changes.threeWay()));
    }

    @Override
    public Optional<CodeChange> importedChange(WorkItemId workItemId) {
        DomainQueryResponse<RunChanges> response = queries.push(new FindImportedChangesQuery(workItemId));
        if (!response.isSuccess()) {
            throw new IllegalStateException("The changes of work item " + workItemId.value() + " cannot be read");
        }
        return Optional.ofNullable(response.getResponse())
                .map(changes -> new CodeChange(changes.baseCommit(), changes.patch(), changes.threeWay()));
    }

    @Override
    public List<AgentReport> agentReports(WorkItemId workItemId) {
        DomainQueryResponse<List<ReportDetails>> response = queries.push(new FindAgentReportsQuery(workItemId));
        if (!response.isSuccess()) {
            throw new IllegalStateException("The reports of work item " + workItemId.value() + " cannot be read");
        }
        return response.getResponse().stream().map(StageResultsAdapter::agentReport).toList();
    }

    private static AgentReport agentReport(ReportDetails report) {
        return new AgentReport(
                report.stage(),
                report.agentRole(),
                report.output(),
                report.findings().stream()
                        .map(f -> new AgentReport.Finding(
                                f.severity(), f.category(), f.path(), f.line(), f.problem(), f.consequence()))
                        .toList(),
                report.suggestedTests(),
                report.earlierFindings().stream()
                        .map(e -> new AgentReport.EarlierFinding(e.id(), e.fixed(), e.reason()))
                        .toList());
    }

    @Override
    public Optional<IncidentReport> incidentReport(WorkItemId workItemId) {
        DomainQueryResponse<IncidentReportDetails> response = queries.push(new FindIncidentReportQuery(workItemId));
        if (!response.isSuccess()) {
            throw new IllegalStateException("The incident report of work item " + workItemId.value() + " cannot be read");
        }
        return Optional.ofNullable(response.getResponse())
                .map(r -> new IncidentReport(
                        r.runId(),
                        r.summary(),
                        r.conclusive(),
                        r.candidates().stream()
                                .map(c -> new IncidentReport.Candidate(c.cause(), c.evidence()))
                                .toList(),
                        r.affectedServices(),
                        r.suspectChanges().stream()
                                .map(c -> new IncidentReport.Suspect(c.commit(), c.reason()))
                                .toList(),
                        r.action(),
                        r.tried()));
    }

    @Override
    public Optional<Diagnosis> diagnosis(WorkItemId workItemId) {
        DomainQueryResponse<DiagnosisDetails> response = queries.push(new FindDiagnosisQuery(workItemId));
        if (!response.isSuccess()) {
            throw new IllegalStateException("The diagnosis of work item " + workItemId.value() + " cannot be read");
        }
        return Optional.ofNullable(response.getResponse())
                .map(d -> new Diagnosis(
                        d.runId(), d.cause(), d.suspectedFlaky(), d.explanation(),
                        d.evidence().stream()
                                .map(e -> new Diagnosis.Evidence(e.check(), e.file(), e.line(), e.text()))
                                .toList(),
                        d.suspectCommits().stream()
                                .map(c -> new Diagnosis.Suspect(c.commit(), c.reason()))
                                .toList(),
                        d.suggestedFix(), d.tried()));
    }

    @Override
    public List<Specification> specifications(WorkItemId workItemId) {
        DomainQueryResponse<List<SpecificationDetails>> response =
                queries.push(new FindSpecificationsQuery(workItemId));
        if (!response.isSuccess()) {
            throw new IllegalStateException(
                    "The specifications of work item " + workItemId.value() + " cannot be read");
        }
        return response.getResponse().stream().map(StageResultsAdapter::specification).toList();
    }

    private static Specification specification(SpecificationDetails version) {
        var content = version.content();
        return new Specification(
                version.number(),
                version.stage(),
                version.agentRole(),
                version.runId(),
                version.createdAt(),
                version.sha256(),
                content.summary(),
                content.criteria().stream()
                        .map(c -> new Specification.Criterion(c.id(), c.text()))
                        .toList(),
                content.assumptions(),
                content.outOfScope(),
                content.designNotes(),
                version.coverage() == null
                        ? null
                        : new Specification.Coverage(
                                version.coverage().agentRole(),
                                version.coverage().criteria().stream()
                                        .map(c -> new Specification.CriterionCoverage(
                                                c.id(),
                                                Specification.State.valueOf(c.state().name()),
                                                c.tests(),
                                                c.reason()))
                                        .toList()));
    }

    @Override
    public Optional<ReleaseNotes> releaseNotes(WorkItemId draftId) {
        DomainQueryResponse<Optional<ReleaseNotesDetails>> response =
                queries.push(new FindReleaseNotesQuery(draftId));
        return response.getResponse().map(notes -> new ReleaseNotes(
                notes.summary(),
                notes.sections().stream()
                        .map(section -> new ReleaseNotes.Section(
                                section.title(),
                                section.entries().stream()
                                        .map(entry -> new ReleaseNotes.Entry(entry.text(), entry.workItems()))
                                        .toList()))
                        .toList()));
    }

    @Override
    public Optional<ScopeProposal> scopeProposal(WorkItemId proposalId) {
        DomainQueryResponse<Optional<ScopeProposalDetails>> response =
                queries.push(new FindScopeProposalQuery(proposalId));
        if (!response.isSuccess()) {
            throw new IllegalStateException("The proposal " + proposalId.value() + " cannot be read");
        }
        return response.getResponse().map(proposal -> new ScopeProposal(
                proposal.summary(),
                proposal.requirements().stream()
                        .map(one -> new ScopeProposal.Judged(
                                one.requirement(),
                                one.servesGoal(),
                                one.reason(),
                                one.workItems().stream()
                                        .map(item -> new ScopeProposal.WorkItem(
                                                item.id(),
                                                item.title(),
                                                item.description(),
                                                item.criteria(),
                                                item.dependsOn()))
                                        .toList()))
                        .toList()));
    }

    @Override
    public Optional<Plan> plan(WorkItemId workItemId) {
        DomainQueryResponse<Optional<PlanDetails>> response = queries.push(new FindPlanQuery(workItemId));
        if (!response.isSuccess()) {
            throw new IllegalStateException("The plan of work item " + workItemId.value() + " cannot be read");
        }
        return response.getResponse().map(plan -> new Plan(
                plan.runId(),
                plan.baseCommit(),
                plan.content().summary(),
                plan.content().tasks().stream()
                        .map(task -> new Plan.Task(
                                task.id(),
                                task.title(),
                                task.description(),
                                task.dependsOn(),
                                task.criteria(),
                                task.areas()))
                        .toList()));
    }

    @Override
    public Results of(WorkItemId workItemId) {
        DomainQueryResponse<StageResultsReport> response = queries.push(new FindStageResultsQuery(workItemId));
        if (!response.isSuccess()) {
            throw new IllegalStateException("The results of work item " + workItemId.value() + " cannot be read");
        }
        var report = response.getResponse();
        return new Results(
                report.changes().map(changes -> new CodeChange(changes.baseCommit(), changes.patch(), changes.threeWay())),
                report.reports().stream()
                        .map(r -> new StageOutput(r.stage(), r.agentRole(), r.output(), r.defectsFound()))
                        .toList(),
                report.claim().map(claim -> new RiskClaim(claim.tier(), claim.reason())));
    }
}
