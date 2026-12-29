package dev.asf.changedelivery.rest;

import dev.asf.agentexecution.api.Diagnosis;
import dev.asf.changedelivery.core.BuildDetails;
import dev.asf.changedelivery.core.DiagnosisDetails;
import dev.asf.changedelivery.core.application.finddiagnosisbuild.FindDiagnosisBuildQuery;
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

/** The diagnosis of a failed build. */
@RestController
public class DiagnosisController {

    private final QueryBus queries;

    public DiagnosisController(QueryBus queries) {
        this.queries = queries;
    }

    @GetMapping("/work-items/{id}/diagnosis")
    public DiagnosisResponse get(@PathVariable UUID id) {
        DomainQueryResponse<DiagnosisDetails> response = queries.push(new FindDiagnosisBuildQuery(new WorkItemId(id)));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "This work item diagnoses no build");
        }
        var found = response.getResponse();
        var diagnosis = found.diagnosis();
        return new DiagnosisResponse(
                found.repository(),
                found.commit(),
                found.number(),
                found.url(),
                found.branch(),
                found.state(),
                found.repeated(),
                found.checks(),
                diagnosis == null ? null : Words.of(diagnosis),
                found.commentUrl(),
                found.reason());
    }

    /**
     * {@code pullRequest} and {@code url} are null for a branch, and {@code branch} for a pull request.
     * {@code diagnosis} is what an agent wrote, null until it has, and for a flaky build. {@code comment} is the
     * address of the comment once posted.
     */
    public record DiagnosisResponse(
            String repository,
            String commit,
            Integer pullRequest,
            String url,
            String branch,
            String state,
            boolean repeated,
            List<BuildDetails.Check> checks,
            Words diagnosis,
            String comment,
            String reason) {}

    /** The claims of the agent. */
    public record Words(
            String cause,
            boolean suspectedFlaky,
            String explanation,
            List<Diagnosis.Evidence> evidence,
            List<Diagnosis.Suspect> suspectCommits,
            String suggestedFix,
            String tried) {

        static Words of(Diagnosis d) {
            return new Words(
                    d.cause(), d.suspectedFlaky(), d.explanation(), d.evidence(), d.suspectCommits(),
                    d.suggestedFix(), d.tried());
        }
    }
}
