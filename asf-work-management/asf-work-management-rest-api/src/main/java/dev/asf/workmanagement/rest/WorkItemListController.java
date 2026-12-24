package dev.asf.workmanagement.rest;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.PageStart;
import dev.asf.workmanagement.core.WorkItemPage;
import dev.asf.workmanagement.core.application.findworkitems.FindWorkItemsQuery;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class WorkItemListController {

    private final QueryBus queries;

    public WorkItemListController(QueryBus queries) {
        this.queries = queries;
    }

    /**
     * Newest first. {@code before} is the {@code next} of the page before; {@code project} and {@code status} can be
     * repeated. {@code started=false} finds what has had no stage yet.
     */
    @GetMapping("/work-items")
    public PageResponse list(
            Principal caller,
            @RequestParam(required = false) List<String> project,
            @RequestParam(required = false) String repository,
            @RequestParam(required = false) String stage,
            @RequestParam(required = false) String started,
            @RequestParam(required = false) List<String> status,
            @RequestParam(required = false) String before,
            @RequestParam(defaultValue = "25") String limit) {
        DomainQueryResponse<WorkItemPage> response = queries.push(new FindWorkItemsQuery(
                caller.getName(), ReportFilters.projects(project), blankToNull(repository), blankToNull(stage),
                started(started), statuses(status), start(before), limit(limit)));
        return PageResponse.of(response.getResponse());
    }

    /** The caller reads what was wrong with the filter, which the error page of the process leaves out. */
    @ExceptionHandler
    ProblemDetail refused(ResponseStatusException e) {
        return e.getBody();
    }

    private static Boolean started(String value) {
        return switch (value == null ? "" : value) {
            case "" -> null;
            case "true" -> true;
            case "false" -> false;
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "started: must be true or false");
        };
    }

    private static Set<WorkItemStatus> statuses(List<String> names) {
        var statuses = EnumSet.noneOf(WorkItemStatus.class);
        for (var name : names == null ? List.<String>of() : names) {
            statuses.add(Arrays.stream(WorkItemStatus.values())
                    .filter(status -> status.name().equals(name))
                    .findFirst()
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "status: must be one of " + Arrays.toString(WorkItemStatus.values()))));
        }
        return statuses;
    }

    private static int limit(String value) {
        try {
            var limit = Integer.parseInt(value);
            if (limit >= 1 && limit <= FindWorkItemsQuery.MAX_LIMIT) {
                return limit;
            }
        } catch (NumberFormatException _) {
            // Answered below, as a number out of range is.
        }
        throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "limit: must be a number from 1 to " + FindWorkItemsQuery.MAX_LIMIT);
    }

    /** Opaque to callers, who only send back what they got. */
    private static String encoded(PageStart start) {
        return start == null
                ? null
                : Base64.getUrlEncoder().withoutPadding().encodeToString(
                        (start.receivedAt() + "|" + start.id()).getBytes(StandardCharsets.UTF_8));
    }

    private static PageStart start(String before) {
        if (blankToNull(before) == null) {
            return null;
        }
        try {
            var parts = new String(Base64.getUrlDecoder().decode(before), StandardCharsets.UTF_8).split("\\|", 2);
            return new PageStart(Instant.parse(parts[0]), new WorkItemId(UUID.fromString(parts[1])));
        } catch (RuntimeException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "before: must be the 'next' of an earlier page", e);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    /** {@code next} is null on the last page. */
    public record PageResponse(List<ItemResponse> items, String next) {

        static PageResponse of(WorkItemPage page) {
            return new PageResponse(page.items().stream().map(ItemResponse::of).toList(), encoded(page.next()));
        }
    }

    /**
     * {@code title} is the first line of the description. {@code tier} is null before the first assessment and
     * {@code cost} before the first run.
     */
    public record ItemResponse(
            UUID id,
            String repository,
            String project,
            String title,
            String status,
            String stage,
            String blockedReason,
            String requester,
            Instant receivedAt,
            Integer tier,
            CostResponse cost) {

        static ItemResponse of(WorkItemPage.Entry entry) {
            var workItem = entry.workItem();
            return new ItemResponse(
                    workItem.id().value(),
                    workItem.repository(),
                    workItem.project(),
                    workItem.title(),
                    workItem.status().name(),
                    workItem.stage(),
                    workItem.blockedReason(),
                    workItem.requester(),
                    workItem.receivedAt(),
                    entry.tier() == null ? null : entry.tier().level(),
                    entry.cost() == null
                            ? null
                            : new CostResponse(entry.cost().usd(), entry.cost().complete()));
        }
    }

    /** {@code complete} is false if a model call had no known price, which {@code usd} leaves out. */
    public record CostResponse(BigDecimal usd, boolean complete) {}
}
