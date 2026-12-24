package dev.asf.governance.rest;

import dev.asf.governance.core.application.findrisk.FindRiskQuery;
import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.governance.core.domain.model.RiskReason;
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

/** Shows people how risky the change of a work item is, and why. */
@RestController
public class RiskController {

    private final QueryBus queries;

    public RiskController(QueryBus queries) {
        this.queries = queries;
    }

    @GetMapping("/work-items/{id}/risk")
    public RiskResponse get(@PathVariable UUID id) {
        DomainQueryResponse<RiskAssessment> response = queries.push(new FindRiskQuery(new WorkItemId(id)));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no assessment of this work item");
        }
        var assessment = response.getResponse();
        return new RiskResponse(
                assessment.tier().level(),
                assessment.policyVersion() == null ? null : assessment.policyVersion().toString(),
                assessment.riskClass(),
                assessment.risk().reasons().stream().map(Reason::of).toList(),
                assessment.assessedAt());
    }

    /**
     * {@code policyVersion} is null for an assessment from before policies had versions, and {@code riskClass}, that of
     * the project, if it had none.
     */
    public record RiskResponse(
            int tier, String policyVersion, String riskClass, List<Reason> reasons, Instant assessedAt) {}

    public record Reason(String rule, int tier, List<String> files, String detail) {

        static Reason of(RiskReason reason) {
            return new Reason(reason.rule(), reason.tier().level(), reason.files(), reason.detail());
        }
    }
}
