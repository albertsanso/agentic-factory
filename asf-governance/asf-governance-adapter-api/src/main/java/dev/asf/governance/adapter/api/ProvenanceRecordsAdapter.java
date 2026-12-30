package dev.asf.governance.adapter.api;

import dev.asf.governance.api.ProvenanceRecords;
import dev.asf.governance.core.Provenance;
import dev.asf.governance.core.application.findprovenance.FindProvenanceQuery;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

public class ProvenanceRecordsAdapter implements ProvenanceRecords {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final QueryBus queries;

    public ProvenanceRecordsAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public Optional<ProvenanceRecord> of(WorkItemId id) {
        DomainQueryResponse<Provenance> response = queries.push(new FindProvenanceQuery(id));
        if (!response.isSuccess()) {
            return Optional.empty();
        }
        var provenance = response.getResponse();
        return Optional.of(new ProvenanceRecord(
                JSON.writeValueAsString(plain(JSON.valueToTree(provenance))),
                provenance.missing().stream()
                        .map(missing -> missing.link() + ": " + missing.reason())
                        .toList(),
                provenance.delivery() == null ? null : provenance.delivery().mergeCommit(),
                provenance.risk() == null ? null : provenance.risk().policyVersion()));
    }

    /** As the REST API shows it: the IDs of the kernel, records of one value, are that value. */
    private static JsonNode plain(JsonNode node) {
        if (node.isObject()) {
            var object = (ObjectNode) node;
            if (object.size() == 1 && object.has("value")) {
                return object.get("value");
            }
            object.propertyNames().forEach(name -> object.set(name, plain(object.get(name))));
        } else if (node.isArray()) {
            for (var i = 0; i < node.size(); i++) {
                ((ArrayNode) node).set(i, plain(node.get(i)));
            }
        }
        return node;
    }
}
