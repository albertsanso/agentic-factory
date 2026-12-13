package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.core.application.findchanges.FindChangesQuery;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.platform.kernel.WorkItemId;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** The result of the agents' work until change delivery can open pull requests: apply it with "git apply". */
@RestController
public class ChangesController {

    private final QueryBus queries;

    public ChangesController(QueryBus queries) {
        this.queries = queries;
    }

    @GetMapping(path = "/work-items/{id}/changes", produces = "text/x-diff;charset=UTF-8")
    public ResponseEntity<String> changes(@PathVariable UUID id) {
        DomainQueryResponse<RunChanges> response = queries.push(new FindChangesQuery(new WorkItemId(id)));
        if (!response.isSuccess()) {
            return ResponseEntity.notFound().build();
        }
        var changes = response.getResponse();
        return ResponseEntity.ok().header("X-Base-Commit", changes.baseCommit()).body(changes.patch());
    }
}
