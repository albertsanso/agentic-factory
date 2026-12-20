package dev.asf.governance.rest;

import dev.asf.governance.core.Provenance;
import dev.asf.governance.core.application.findauditentries.FindAuditEntriesQuery;
import dev.asf.governance.core.application.findprovenance.FindProvenanceByCommitQuery;
import dev.asf.governance.core.application.findprovenance.FindProvenanceQuery;
import dev.asf.governance.core.domain.model.StoredAuditEntry;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.json.JsonMapper;

/** Where a change came from, and the journal of what people did. Only operators and auditors may call it. */
@RestController
public class AuditController {

    private final QueryBus queries;
    private final JsonMapper json = JsonMapper.builder().build();

    public AuditController(QueryBus queries) {
        this.queries = queries;
    }

    @GetMapping("/work-items/{id}/provenance")
    public JsonNode ofWorkItem(@PathVariable UUID id) {
        DomainQueryResponse<Provenance> response = queries.push(new FindProvenanceQuery(new WorkItemId(id)));
        return answer(response, "There is no such work item");
    }

    /** The full SHA of the merge commit of a pull request, or of a commit that the factory pushed for it. */
    @GetMapping("/commits/{sha}/provenance")
    public JsonNode ofCommit(@PathVariable String sha) {
        DomainQueryResponse<Provenance> response = queries.push(new FindProvenanceByCommitQuery(sha));
        return answer(response, "The factory knows no such commit");
    }

    /** Oldest first; {@code after} is the {@code seq} of the last entry that the caller has seen. */
    @GetMapping("/audit-entries")
    public EntriesResponse entries(
            @RequestParam(required = false) UUID workItemId,
            @RequestParam(required = false) Long after,
            @RequestParam(required = false) Integer limit) {
        DomainQueryResponse<List<StoredAuditEntry>> response = queries.push(new FindAuditEntriesQuery(
                workItemId == null ? null : new WorkItemId(workItemId), after, limit));
        var entries = response.getResponse().stream().map(AuditController::entry).toList();
        return new EntriesResponse(entries, entries.isEmpty() ? null : entries.getLast().seq());
    }

    private JsonNode answer(DomainQueryResponse<Provenance> response, String notFound) {
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, notFound);
        }
        return plain(json.valueToTree(response.getResponse()));
    }

    /** The IDs of the kernel are records of one value; the answer shows them as that value. */
    private static JsonNode plain(JsonNode node) {
        if (node.isObject()) {
            var object = (ObjectNode) node;
            if (object.size() == 1 && object.has("value")) {
                return object.get("value");
            }
            object.propertyNames().forEach(name -> object.set(name, plain(object.get(name))));
        } else if (node.isArray()) {
            for (var i = 0; i < node.size(); i++) {
                ((tools.jackson.databind.node.ArrayNode) node).set(i, plain(node.get(i)));
            }
        }
        return node;
    }

    private static Entry entry(StoredAuditEntry stored) {
        var entry = stored.entry();
        return new Entry(
                stored.seq(),
                entry.eventId(),
                entry.recordedAt(),
                entry.type(),
                entry.workItemId() == null ? null : entry.workItemId().value(),
                entry.runId() == null ? null : entry.runId().value(),
                entry.actor(),
                entry.actorSource() == null ? null : entry.actorSource().name(),
                entry.detail());
    }

    /** {@code last} is the value to pass as {@code after} for the next page; null when there are no entries. */
    public record EntriesResponse(List<Entry> entries, Long last) {}

    public record Entry(
            long seq,
            UUID eventId,
            Instant recordedAt,
            String type,
            UUID workItemId,
            UUID runId,
            String actor,
            String actorSource,
            Map<String, String> detail) {}
}
