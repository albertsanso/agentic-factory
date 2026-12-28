package dev.asf.preview.core.application.routevisit;

import dev.asf.preview.core.Launcher;
import dev.asf.preview.core.Route;
import dev.asf.preview.core.Secrets;
import dev.asf.preview.core.domain.model.PreviewState;
import dev.asf.preview.core.domain.port.PreviewRepository;
import dev.asf.preview.core.domain.port.VisitRepository;
import dev.asf.preview.core.domain.port.VisitorSessions;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.api.WorkItemApi;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RouteVisitCommandHandler extends DomainCommandHandler<RouteVisitCommand> {

    private final PreviewRepository previews;
    private final VisitRepository visits;
    private final VisitorSessions sessions;
    private final Projects projects;
    private final WorkItemApi workItems;

    public RouteVisitCommandHandler(
            PreviewRepository previews,
            VisitRepository visits,
            VisitorSessions sessions,
            Projects projects,
            WorkItemApi workItems) {
        this.previews = previews;
        this.visits = visits;
        this.sessions = sessions;
        this.projects = projects;
        this.workItems = workItems;
    }

    @Override
    public DomainCommandResponse handle(RouteVisitCommand command) {
        return DomainCommandResponse.successResponse(route(command));
    }

    private Route route(RouteVisitCommand command) {
        var id = command.workItemId();
        var cookie = Secrets.hash(command.cookie());
        var visit = visits.find(cookie, id).orElse(null);
        if (visit == null
                || sessions.userOf(visit.session()).filter(visit.user()::equals).isEmpty()
                || workItems.find(id)
                        .filter(workItem -> projects.accessOf(visit.user()).allows(workItem.project()))
                        .isEmpty()) {
            return Route.of(Route.State.DENIED);
        }
        var preview = previews.findLatest(id).orElse(null);
        if (preview == null || preview.state() == PreviewState.ENDING || preview.state() == PreviewState.ENDED) {
            return Route.of(Route.State.ENDED);
        }
        if (preview.state() == PreviewState.FAILED) {
            return Route.of(Route.State.FAILED);
        }
        var answering = preview.answering().orElse(null);
        if (answering == null) {
            return Route.of(Route.State.STARTING);
        }
        var sandbox = Launcher.sandbox(preview, answering.number());
        return new Route(
                Route.State.RUNNING, sandbox.runId(), sandbox.attempt(),
                visits.firstSight(cookie, answering.number()));
    }
}
