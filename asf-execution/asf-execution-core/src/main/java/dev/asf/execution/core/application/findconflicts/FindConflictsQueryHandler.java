package dev.asf.execution.core.application.findconflicts;

import dev.asf.execution.core.SandboxService;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindConflictsQueryHandler extends DomainQueryHandler<FindConflictsQuery, List<String>> {

    private final SandboxService sandboxes;

    public FindConflictsQueryHandler(SandboxService sandboxes) {
        this.sandboxes = sandboxes;
    }

    @Override
    public DomainQueryResponse<List<String>> handle(FindConflictsQuery query) {
        return DomainQueryResponse.sucessResponse(sandboxes.conflicts(query.key()));
    }
}
