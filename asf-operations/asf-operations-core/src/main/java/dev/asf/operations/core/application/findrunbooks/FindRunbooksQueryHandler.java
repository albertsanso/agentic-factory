package dev.asf.operations.core.application.findrunbooks;

import dev.asf.operations.core.RunbookDetails;
import dev.asf.operations.core.domain.model.Runbook;
import dev.asf.operations.core.domain.port.RunbookRepository;
import dev.asf.projectworkflow.api.Projects;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindRunbooksQueryHandler extends DomainQueryHandler<FindRunbooksQuery, List<RunbookDetails>> {

    private final RunbookRepository runbooks;
    private final Projects projects;

    public FindRunbooksQueryHandler(RunbookRepository runbooks, Projects projects) {
        this.runbooks = runbooks;
        this.projects = projects;
    }

    @Override
    public DomainQueryResponse<List<RunbookDetails>> handle(FindRunbooksQuery query) {
        var access = projects.accessOf(query.person());
        var all = runbooks.all();
        return DomainQueryResponse.sucessResponse(all.stream()
                .filter(one -> access.allows(projects.ofRepository(one.repository()).key()))
                .map(one -> new RunbookDetails(
                        one.name(),
                        one.version(),
                        one.repository(),
                        one.digest(),
                        one.actions(),
                        one.approval(),
                        Runbook.counting(all, one.repository()).stream()
                                .anyMatch(c -> c.name().equals(one.name()) && c.version().equals(one.version()))))
                .toList());
    }
}
