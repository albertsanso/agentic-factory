package dev.asf.workmanagement.rest;

import dev.asf.workmanagement.core.Overview;
import dev.asf.workmanagement.core.StageCounts;
import dev.asf.workmanagement.core.application.findoverview.FindOverviewQuery;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OverviewController {

    private final QueryBus queries;

    public OverviewController(QueryBus queries) {
        this.queries = queries;
    }

    /** The open work of the projects that the caller may see, or of those among them that are named. */
    @GetMapping("/overview")
    public OverviewResponse overview(Principal caller, @RequestParam(required = false) List<String> project) {
        DomainQueryResponse<Overview> response =
                queries.push(new FindOverviewQuery(caller.getName(), ReportFilters.projects(project)));
        return OverviewResponse.of(response.getResponse());
    }

    /**
     * {@code awaitingDecision} is how many of the {@code open} work items wait at a gate, whoever may decide it.
     * {@code reviews} are the automatic merges that the caller can review, and {@code automaticMergingStopped} is null
     * while it runs and for those who see only some projects.
     */
    public record OverviewResponse(
            int open,
            int awaitingDecision,
            List<StageResponse> stages,
            BlockedResponse blocked,
            List<IterationResponse> iterations,
            List<CampaignController.SummaryResponse> campaigns,
            List<ReviewResponse> reviews,
            StopResponse automaticMergingStopped) {

        static OverviewResponse of(Overview overview) {
            return new OverviewResponse(
                    overview.stages().open(),
                    overview.stages().awaitingDecision(),
                    overview.stages().rows().stream().map(StageResponse::of).toList(),
                    new BlockedResponse(
                            overview.blocked().count(),
                            overview.blocked().longest().stream()
                                    .map(BlockedItemResponse::of)
                                    .toList()),
                    overview.iterations().stream()
                            .map(one -> new IterationResponse(
                                    one.project(), one.number(), one.goal(), one.endsAt(), one.committed(),
                                    one.finished()))
                            .toList(),
                    overview.campaigns().stream().map(CampaignController.SummaryResponse::of).toList(),
                    overview.reviews().stream()
                            .map(one -> new ReviewResponse(
                                    one.work().id().value(), one.work().title(), one.work().project(),
                                    one.work().repository(), one.since()))
                            .toList(),
                    overview.stop() == null
                            ? null
                            : new StopResponse(overview.stop().actor(), overview.stop().since()));
        }
    }

    /** A merged change that waits for the caller's review since {@code since}. */
    public record ReviewResponse(UUID id, String title, String project, String repository, Instant since) {}

    public record StopResponse(String actor, Instant since) {}

    /** {@code place} is NOT_STARTED, STAGE (the only one with a {@code stage}), DELIVERY or REVIEW. */
    public record StageResponse(String place, String stage, int working, int waiting, int blocked, int paused) {

        static StageResponse of(StageCounts.Row row) {
            return new StageResponse(
                    row.place().name(), row.stage(), row.working(), row.waiting(), row.blocked(), row.paused());
        }
    }

    /** What the caller can answer or retry. {@code items} are those that wait the longest. */
    public record BlockedResponse(int count, List<BlockedItemResponse> items) {}

    /** {@code exact} is false if it is not known when it was blocked: {@code since} is then when its intent arrived. */
    public record BlockedItemResponse(
            UUID id,
            String title,
            String project,
            String repository,
            String stage,
            String reason,
            List<String> actions,
            Instant since,
            boolean exact) {

        static BlockedItemResponse of(Overview.Waiting waiting) {
            var work = waiting.work();
            return new BlockedItemResponse(
                    work.id().value(),
                    work.title(),
                    work.project(),
                    work.repository(),
                    work.stage(),
                    work.reason(),
                    work.actions().stream().map(Enum::name).sorted().toList(),
                    waiting.since(),
                    waiting.exact());
        }
    }

    /** {@code finished} of the {@code committed} requirements are delivered. */
    public record IterationResponse(
            String project, int number, String goal, Instant endsAt, int committed, int finished) {}
}
