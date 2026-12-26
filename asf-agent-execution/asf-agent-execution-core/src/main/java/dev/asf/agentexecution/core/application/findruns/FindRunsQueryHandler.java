package dev.asf.agentexecution.core.application.findruns;

import dev.asf.agentexecution.core.RunPage;
import dev.asf.agentexecution.core.RunSummary;
import dev.asf.agentexecution.core.domain.port.RunListing;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/**
 * A page is named by the request time and the ID of its last run, not by a number, so that runs that are requested
 * between two pages neither repeat nor hide one.
 */
public class FindRunsQueryHandler extends DomainQueryHandler<FindRunsQuery, RunPage> {

    public static final int PAGE = 50;

    private final RunListing runs;

    public FindRunsQueryHandler(RunListing runs) {
        this.runs = runs;
    }

    @Override
    public DomainQueryResponse<RunPage> handle(FindRunsQuery query) {
        RunListing.Position after = null;
        if (query.before() != null) {
            try {
                after = position(query.before());
            } catch (IllegalArgumentException | ArithmeticException | java.time.DateTimeException e) {
                return DomainQueryResponse.failResponse(null);
            }
        }
        var found = runs.find(query.filter(), after, PAGE + 1);
        if (found.size() <= PAGE) {
            return DomainQueryResponse.sucessResponse(new RunPage(found, null));
        }
        var page = found.subList(0, PAGE);
        return DomainQueryResponse.sucessResponse(new RunPage(page, cursor(page.getLast())));
    }

    /** Microseconds, as the database keeps them. */
    private static String cursor(RunSummary last) {
        return ChronoUnit.MICROS.between(Instant.EPOCH, last.requestedAt()) + "." + last.runId();
    }

    private static RunListing.Position position(String cursor) {
        var dot = cursor.indexOf('.');
        if (dot < 0) {
            throw new IllegalArgumentException("No cursor");
        }
        return new RunListing.Position(
                Instant.EPOCH.plus(Long.parseLong(cursor.substring(0, dot)), ChronoUnit.MICROS),
                UUID.fromString(cursor.substring(dot + 1)));
    }
}
