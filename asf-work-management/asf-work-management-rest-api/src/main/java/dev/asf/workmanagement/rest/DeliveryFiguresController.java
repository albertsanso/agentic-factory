package dev.asf.workmanagement.rest;

import dev.asf.workmanagement.core.DeliveryFigure;
import dev.asf.workmanagement.core.DeliveryFigures;
import dev.asf.workmanagement.core.DeliveryFigures.Change;
import dev.asf.workmanagement.core.DeliveryFigures.Contribution;
import dev.asf.workmanagement.core.IterationReport.Cost;
import dev.asf.workmanagement.core.Period;
import dev.asf.workmanagement.core.application.finddeliveryfigures.FindDeliveryFiguresQuery;
import dev.asf.workmanagement.core.application.findfigurework.FindFigureWorkQuery;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** How well the factory delivers, and the work items behind each figure. */
@RestController
public class DeliveryFiguresController {

    private static final Map<String, DeliveryFigure> FIGURES = Map.of(
            "lead-time", DeliveryFigure.LEAD_TIME,
            "acceptance", DeliveryFigure.ACCEPTANCE,
            "cost", DeliveryFigure.COST,
            "time-to-production", DeliveryFigure.TIME_TO_PRODUCTION);

    private final QueryBus queries;
    private final Clock clock;

    public DeliveryFiguresController(QueryBus queries, Clock clock) {
        this.queries = queries;
        this.clock = clock;
    }

    /** {@code until} is now if it is not given. With the one of an answer, a list holds what its figure counts. */
    @GetMapping("/delivery-figures")
    public FiguresResponse figures(
            Principal caller,
            @RequestParam(required = false) List<String> project,
            @RequestParam(defaultValue = "30") String days,
            @RequestParam(required = false) String until) {
        var period = period(days, until);
        DomainQueryResponse<DeliveryFigures> response = queries.push(
                new FindDeliveryFiguresQuery(caller.getName(), ReportFilters.projects(project), period));
        return FiguresResponse.of(period, response.getResponse());
    }

    /** Exactly the work items that the figure counts for the same parameters, the last to end first. */
    @GetMapping("/delivery-figures/work-items")
    public FigureWorkResponse workItems(
            Principal caller,
            @RequestParam(required = false) List<String> project,
            @RequestParam(defaultValue = "30") String days,
            @RequestParam(required = false) String until,
            @RequestParam(required = false) String figure) {
        var chosen = figure == null ? null : FIGURES.get(figure);
        if (chosen == null) {
            throw refusal("figure: must be one of " + FIGURES.keySet().stream().sorted().toList());
        }
        var period = period(days, until);
        DomainQueryResponse<List<Contribution>> response = queries.push(
                new FindFigureWorkQuery(caller.getName(), ReportFilters.projects(project), period, chosen));
        return new FigureWorkResponse(
                figure,
                period.days(),
                period.from(),
                period.until(),
                response.getResponse().stream()
                        .map(one -> ItemResponse.of(chosen, one))
                        .toList());
    }

    /** The caller reads what was wrong with the parameters, which the error page of the process leaves out. */
    @ExceptionHandler
    ProblemDetail refused(ResponseStatusException e) {
        return e.getBody();
    }

    private Period period(String days, String until) {
        // As precise as an address needs it, and as the journal keeps it.
        var now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        var end = now;
        if (until != null && !until.isBlank()) {
            try {
                end = Instant.parse(until);
            } catch (DateTimeParseException e) {
                throw refusal("until: must be a time such as 2026-12-15T09:10:00Z");
            }
            if (end.isAfter(now)) {
                throw refusal("until: must not be in the future");
            }
            // PostgreSQL knows no time before this either, and no work is that old.
            if (end.isBefore(Instant.EPOCH)) {
                throw refusal("until: must not be before 1970");
            }
        }
        try {
            return new Period(Integer.parseInt(days), end);
        } catch (IllegalArgumentException e) {
            throw refusal("days: must be one of " + Period.LENGTHS.stream().sorted().toList());
        }
    }

    private static ResponseStatusException refusal(String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, why);
    }

    public record FiguresResponse(
            int days,
            Instant from,
            Instant until,
            LeadTimeResponse leadTime,
            AcceptanceResponse acceptance,
            MergedCostResponse cost,
            LeadTimeResponse timeToProduction) {

        static FiguresResponse of(Period period, DeliveryFigures figures) {
            var lead = figures.leadTime();
            var acceptance = figures.acceptance();
            var cost = figures.cost();
            return new FiguresResponse(
                    period.days(),
                    period.from(),
                    period.until(),
                    new LeadTimeResponse(
                            lead.count(), seconds(lead.median()),
                            ChangeResponse.of(lead.change(), DeliveryFiguresController::seconds)),
                    new AcceptanceResponse(
                            acceptance.count(), acceptance.accepted(), acceptance.unknown(), acceptance.notReviewed(),
                            acceptance.share(),
                            ChangeResponse.of(acceptance.change(), Function.identity())),
                    new MergedCostResponse(
                            cost.count(), cost.average(), cost.complete(),
                            new NothingResponse(
                                    cost.cameToNothing().count(), CostResponse.of(cost.cameToNothing().cost())),
                            ChangeResponse.of(cost.change(), Function.identity())),
                    new LeadTimeResponse(
                            figures.timeToProduction().count(), seconds(figures.timeToProduction().median()),
                            ChangeResponse.of(
                                    figures.timeToProduction().change(), DeliveryFiguresController::seconds)));
        }
    }

    private static Long seconds(Duration duration) {
        return duration == null ? null : duration.toSeconds();
    }

    /** {@code medianSeconds} is null if there is nothing to count. */
    public record LeadTimeResponse(int count, Long medianSeconds, ChangeResponse change) {}

    /**
     * {@code share} is from 0 to 1, and null if there is nothing to count. {@code unknown} were left out, and so were
     * {@code notReviewed}, which the factory merged and nobody reviewed.
     */
    public record AcceptanceResponse(
            int count, int accepted, int unknown, int notReviewed, BigDecimal share, ChangeResponse change) {}

    /** {@code averageUsd} is null if nothing was merged, and a lower bound if not {@code complete}. */
    public record MergedCostResponse(
            int count, BigDecimal averageUsd, boolean complete, NothingResponse cameToNothing, ChangeResponse change) {}

    /** The work that was cancelled, also by closing its pull request. */
    public record NothingResponse(int count, CostResponse cost) {}

    /**
     * {@code previous} is the value of the period before in the unit of the figure, or null. {@code verdict} is BETTER,
     * WORSE or EQUAL, or null for the {@code reason} NO_DATA, NO_PREVIOUS_DATA or LOWER_BOUND.
     */
    public record ChangeResponse(Number previous, String verdict, String reason) {

        static <T> ChangeResponse of(Change<T> change, Function<T, ? extends Number> number) {
            return new ChangeResponse(
                    change.previous() == null ? null : number.apply(change.previous()),
                    change.verdict() == null ? null : change.verdict().name(),
                    change.reason() == null ? null : change.reason().name());
        }
    }

    public record FigureWorkResponse(
            String figure, int days, Instant from, Instant until, List<ItemResponse> items) {}

    /**
     * What a work item adds to the figure: one of {@code leadTimeSeconds}, {@code accepted} with its {@code reasons}, and
     * {@code cost}; the others are null. {@code pullRequest} is its address, or null.
     */
    public record ItemResponse(
            UUID id,
            String title,
            String project,
            String repository,
            String pullRequest,
            Instant receivedAt,
            Instant endedAt,
            Long leadTimeSeconds,
            Boolean accepted,
            List<String> reasons,
            CostResponse cost) {

        static ItemResponse of(DeliveryFigure figure, Contribution one) {
            var change = one.change();
            var work = change.work();
            return new ItemResponse(
                    work.id().value(),
                    work.title(),
                    work.project(),
                    work.repository(),
                    change.pullRequest().url(),
                    work.receivedAt(),
                    change.endedAt(),
                    figure == DeliveryFigure.LEAD_TIME ? seconds(change.leadTime()) : null,
                    one.accepted(),
                    one.reasons().stream().map(Enum::name).collect(Collectors.toList()),
                    figure == DeliveryFigure.COST ? CostResponse.of(change.cost()) : null);
        }
    }

    /** {@code complete} is false if a model call had no known price, which {@code usd} leaves out. */
    public record CostResponse(BigDecimal usd, boolean complete) {

        static CostResponse of(Cost cost) {
            return new CostResponse(cost.usd(), cost.complete());
        }
    }
}
