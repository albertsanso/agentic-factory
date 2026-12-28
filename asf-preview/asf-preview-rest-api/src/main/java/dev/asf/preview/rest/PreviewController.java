package dev.asf.preview.rest;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.portal.PortalSessions;
import dev.asf.preview.core.application.openvisit.OpenVisitCommand;
import jakarta.servlet.http.HttpServletRequest;
import dev.asf.preview.core.PreviewDetails;
import dev.asf.preview.core.PreviewRejected;
import dev.asf.preview.core.application.findpreview.FindPreviewQuery;
import dev.asf.preview.core.application.startpreview.StartPreviewCommand;
import dev.asf.preview.core.application.stoppreview.StopPreviewCommand;
import java.security.Principal;
import java.time.Instant;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The preview of a work item: start, stop and look at it. */
@RestController
public class PreviewController {

    private final CommandBus commands;
    private final QueryBus queries;

    private final PortalSessions sessions;

    public PreviewController(CommandBus commands, QueryBus queries, PortalSessions sessions) {
        this.sessions = sessions;
        this.commands = commands;
        this.queries = queries;
    }

    /** Starts one, or answers with the one that is live already. */
    @PostMapping("/work-items/{id}/preview")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PreviewResponse start(@PathVariable UUID id, Principal user) {
        commands.push(new StartPreviewCommand(new WorkItemId(id), user.getName()));
        return get(id);
    }

    /** An address that opens the preview in the browser, once and within a minute. For the portal only. */
    @PostMapping("/work-items/{id}/preview/visits")
    public VisitResponse visit(@PathVariable UUID id, Principal user, HttpServletRequest request) {
        var session = sessions.reference(request).orElse(null);
        var address = commands.push(new OpenVisitCommand(new WorkItemId(id), user.getName(), session));
        return new VisitResponse((String) address.getResponse());
    }

    public record VisitResponse(String url) {}

    @DeleteMapping("/work-items/{id}/preview")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void stop(@PathVariable UUID id, Principal user) {
        commands.push(new StopPreviewCommand(new WorkItemId(id), user.getName(), "Stopped by " + user.getName()));
    }

    @GetMapping("/work-items/{id}/preview")
    public PreviewResponse get(@PathVariable UUID id) {
        DomainQueryResponse<PreviewDetails> response = queries.push(new FindPreviewQuery(new WorkItemId(id)));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such work item");
        }
        var details = response.getResponse();
        return new PreviewResponse(
                details.startable(),
                details.state(),
                details.startedBy(),
                details.startedAt(),
                details.endsAt(),
                details.version(),
                details.next(),
                details.reason(),
                details.output(),
                details.address());
    }

    /**
     * {@code startable} says whether a preview can be asked for now; all else is null without one.
     * {@code state} is {@code STARTING}, {@code RUNNING}, {@code FAILED}, {@code ENDING} or {@code ENDED}.
     * {@code version} is what answers, or is starting; {@code next} a newer one that starts meanwhile. {@code output}
     * is what the application printed when it did not start: data of generated code, not to be trusted.
     */
    public record PreviewResponse(
            boolean startable,
            String state,
            String startedBy,
            Instant startedAt,
            Instant endsAt,
            String version,
            String next,
            String reason,
            String output,
            String address) {}

    @ExceptionHandler
    ProblemDetail onRejected(PreviewRejected rejected) {
        var status = switch (rejected.reason()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case REFUSED, LIMIT -> HttpStatus.CONFLICT;
        };
        return ProblemDetail.forStatusAndDetail(status, rejected.getMessage());
    }
}
