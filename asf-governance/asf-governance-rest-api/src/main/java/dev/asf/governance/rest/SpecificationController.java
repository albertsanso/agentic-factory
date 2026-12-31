package dev.asf.governance.rest;

import dev.asf.agentexecution.api.Specification;
import dev.asf.governance.core.SpecificationVersion;
import dev.asf.governance.core.application.findworkitemspecifications.FindWorkItemSpecificationsQuery;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Shows people what an intent was specified as, and which version its requester approved. */
@RestController
public class SpecificationController {

    private final QueryBus queries;

    public SpecificationController(QueryBus queries) {
        this.queries = queries;
    }

    /** Every version, oldest first; empty for work whose workflow has no such stage. */
    @GetMapping("/work-items/{id}/specifications")
    public List<SpecificationResponse> ofWorkItem(@PathVariable UUID id) {
        DomainQueryResponse<List<SpecificationVersion>> response =
                queries.push(new FindWorkItemSpecificationsQuery(new WorkItemId(id)));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return response.getResponse().stream().map(SpecificationResponse::of).toList();
    }

    /**
     * {@code change} is what a decision about this version names. {@code stage} and {@code runId} are null for the brief of
     * a campaign. {@code coverage} is in the words of an agent, one
     * entry per criterion; it is null for a version that is not approved or that nobody tested yet.
     */
    public record SpecificationResponse(
            int version,
            String stage,
            String agentRole,
            UUID runId,
            Instant createdAt,
            String change,
            String summary,
            List<Criterion> criteria,
            List<String> assumptions,
            List<String> outOfScope,
            String designNotes,
            String approvedBy,
            Instant approvedAt,
            Coverage coverage) {

        static SpecificationResponse of(SpecificationVersion version) {
            var specification = version.specification();
            return new SpecificationResponse(
                    specification.number(),
                    specification.stage(),
                    specification.agentRole(),
                    specification.runId() == null ? null : specification.runId().value(),
                    specification.createdAt(),
                    specification.sha256(),
                    specification.summary(),
                    specification.criteria().stream()
                            .map(criterion -> new Criterion(criterion.id(), criterion.text()))
                            .toList(),
                    specification.assumptions(),
                    specification.outOfScope(),
                    specification.designNotes(),
                    version.approvedBy(),
                    version.approvedAt(),
                    version.approved() ? Coverage.of(specification.coverage()) : null);
        }
    }

    public record Criterion(String id, String text) {}

    public record Coverage(String agentRole, List<CriterionCoverage> criteria) {

        static Coverage of(Specification.Coverage coverage) {
            return coverage == null
                    ? null
                    : new Coverage(
                            coverage.agentRole(),
                            coverage.criteria().stream()
                                    .map(c -> new CriterionCoverage(c.id(), c.state().name(), c.tests(), c.reason()))
                                    .toList());
        }
    }

    /** {@code state} is {@code COVERED}, {@code NOT_COVERED} or {@code NOT_REPORTED}. */
    public record CriterionCoverage(String id, String state, List<String> tests, String reason) {}
}
