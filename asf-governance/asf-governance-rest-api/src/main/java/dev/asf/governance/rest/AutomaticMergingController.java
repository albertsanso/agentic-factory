package dev.asf.governance.rest;

import dev.asf.governance.core.MergeRefusal;
import dev.asf.governance.core.MergeSampleDetails;
import dev.asf.governance.core.SwitchDetails;
import dev.asf.governance.core.application.decidemergesample.DecideMergeSampleCommand;
import dev.asf.governance.core.application.findautomaticmerging.FindAutomaticMergingQuery;
import dev.asf.governance.core.application.findmergesample.FindMergeSampleQuery;
import dev.asf.governance.core.application.findmergesamples.FindMergeSamplesQuery;
import dev.asf.governance.core.application.resumeautomaticmerging.ResumeAutomaticMergingCommand;
import dev.asf.governance.core.application.stopautomaticmerging.StopAutomaticMergingCommand;
import dev.asf.platform.kernel.WorkItemId;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Where people stop automatic merging and lift the stop, and review what merged without them. */
@RestController
public class AutomaticMergingController {

    private final CommandBus commands;
    private final QueryBus queries;

    public AutomaticMergingController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    /** Whether it runs or is stopped. Who did it, when and why is null for those who may not know. */
    @GetMapping("/automatic-merging")
    public SwitchResponse state(Principal caller) {
        DomainQueryResponse<SwitchDetails> response = queries.push(new FindAutomaticMergingQuery(caller.getName()));
        if (!response.isSuccess()) {
            return new SwitchResponse(false, null, null, null);
        }
        var last = response.getResponse();
        return new SwitchResponse(last.stopped(), last.actor(), last.at(), last.reason());
    }

    @PostMapping("/automatic-merging/stop")
    public SwitchResponse stop(Principal caller) {
        accepted(commands.push(new StopAutomaticMergingCommand(caller.getName())));
        return state(caller);
    }

    @PostMapping("/automatic-merging/resume")
    public SwitchResponse resume(@RequestBody ResumeRequest request, Principal caller) {
        accepted(commands.push(new ResumeAutomaticMergingCommand(request.reason(), caller.getName())));
        return state(caller);
    }

    /** Those that wait in the projects that the caller sees, the longest waiting first. */
    @GetMapping("/merge-samples")
    public List<SampleResponse> samples(Principal caller) {
        DomainQueryResponse<List<MergeSampleDetails>> response =
                queries.push(new FindMergeSamplesQuery(caller.getName()));
        return response.getResponse().stream().map(SampleResponse::of).toList();
    }

    /** 404 for work whose change the factory did not merge. */
    @GetMapping("/work-items/{id}/merge-sample")
    public SampleResponse sample(@PathVariable UUID id, Principal caller) {
        DomainQueryResponse<MergeSampleDetails> response =
                queries.push(new FindMergeSampleQuery(new WorkItemId(id), caller.getName()));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "The factory did not merge a change of this work item");
        }
        return SampleResponse.of(response.getResponse());
    }

    @PostMapping("/work-items/{id}/merge-sample")
    public SampleResponse review(
            @PathVariable UUID id, @RequestBody ReviewRequest request, Principal caller) {
        if (request.defect() == null || request.mergeCommit() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "mergeCommit and defect are required");
        }
        accepted(commands.push(new DecideMergeSampleCommand(
                new WorkItemId(id), request.mergeCommit(), request.defect(), request.description(),
                caller.getName())));
        return sample(id, caller);
    }

    private static void accepted(DomainCommandResponse response) {
        if (response.isSuccess()) {
            return;
        }
        var refusal = (MergeRefusal) response.getResponse();
        var status = switch (refusal.rejection()) {
            case NOT_ALLOWED, MAY_NOT_LIFT, REQUESTER, NOT_A_REVIEWER -> HttpStatus.FORBIDDEN;
            case NO_REASON, NO_DESCRIPTION, DESCRIPTION_TOO_LONG -> HttpStatus.BAD_REQUEST;
            case OUTDATED, NOT_DRAWN, ALREADY_DECIDED, ANOTHER_COMMIT -> HttpStatus.CONFLICT;
            case UNKNOWN -> HttpStatus.NOT_FOUND;
        };
        throw new ResponseStatusException(status, refusal.message());
    }

    public record ResumeRequest(String reason) {}

    /** {@code mergeCommit} is that of the merge that the caller looked at. */
    public record ReviewRequest(String mergeCommit, Boolean defect, String description) {}

    public record SwitchResponse(boolean stopped, String actor, Instant at, String reason) {}

    /**
     * {@code state} is NOT_DRAWN, WAITING, PASSED or DEFECT. {@code decidable} says whether the caller can review it
     * now, and {@code reason} why not, or null.
     */
    public record SampleResponse(
            UUID workItemId,
            String project,
            String mergeCommit,
            Instant mergedAt,
            String state,
            String decidedBy,
            Instant decidedAt,
            String description,
            boolean decidable,
            String reason) {

        static SampleResponse of(MergeSampleDetails sample) {
            return new SampleResponse(
                    sample.workItemId().value(), sample.project(), sample.mergeCommit(), sample.mergedAt(),
                    sample.state().name(), sample.decidedBy(), sample.decidedAt(), sample.description(),
                    sample.decidable(), sample.reason());
        }
    }
}
