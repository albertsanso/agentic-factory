package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.core.ReportDetails;
import dev.asf.agentexecution.core.application.findagentreports.FindAgentReportsQuery;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * What the agents of a work item reported, the latest report of each stage. It is how people read defects that work
 * without a pull request shows. All of it was written by an agent and is untrusted.
 */
@RestController
public class ReportController {

    private final QueryBus queries;

    public ReportController(QueryBus queries) {
        this.queries = queries;
    }

    @GetMapping("/work-items/{id}/reports")
    public List<ReportResponse> ofWorkItem(@PathVariable UUID id) {
        DomainQueryResponse<List<ReportDetails>> response =
                queries.push(new FindAgentReportsQuery(new WorkItemId(id)));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return response.getResponse().stream().map(ReportResponse::of).toList();
    }

    /** {@code writtenBy} is always {@code agent}: nothing here is established by the factory. */
    public record ReportResponse(
            String stage, String role, String writtenBy, String text, List<Finding> findings) {

        static ReportResponse of(ReportDetails report) {
            return new ReportResponse(
                    report.stage(),
                    report.agentRole(),
                    "agent",
                    report.output(),
                    report.findings().stream()
                            .map(f -> new Finding(
                                    f.severity(), f.category(), f.path(), f.line(), f.problem(), f.consequence()))
                            .toList());
        }
    }

    public record Finding(
            String severity, String category, String path, int line, String problem, String consequence) {}
}
