package dev.asf.preview.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.preview.core.application.routevisit.RouteVisitCommand;
import dev.asf.preview.core.application.routevisit.RouteVisitCommandHandler;
import dev.asf.preview.core.domain.model.Preview;
import dev.asf.preview.core.domain.model.PreviewVersion;
import dev.asf.preview.core.domain.model.Visit;
import dev.asf.preview.core.domain.port.PreviewRepository;
import dev.asf.preview.core.domain.port.VisitRepository;
import dev.asf.projectworkflow.api.ProjectAccess;
import dev.asf.projectworkflow.api.Projects;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Who may see a preview is asked at each request. */
class RouteVisitTest {

    private final Fakes fakes = new Fakes();
    private final Preview preview = Preview.start(
            new UUID(0, 9), Fakes.WORK, "demo", "ann", PreviewVersion.ofChange("a"), Instant.EPOCH,
            Duration.ofHours(1));
    private Optional<String> user = Optional.of("ann");
    private boolean access = true;

    @Test
    void goesToWhatAnswersForSomebodyWithASessionAndAccess() {
        preview.ready(1);

        assertEquals(Route.State.RUNNING, route());
    }

    @Test
    void refusesOnceAccessIsWithdrawn() {
        preview.ready(1);
        access = false;

        assertEquals(Route.State.DENIED, route());
    }

    @Test
    void refusesOnceTheSessionOrItsUserIsGone() {
        preview.ready(1);
        user = Optional.empty();
        assertEquals(Route.State.DENIED, route());

        user = Optional.of("another");
        assertEquals(Route.State.DENIED, route());
    }

    @Test
    void saysHowThePreviewStandsOnlyToSomebodyWhoMaySeeIt() {
        assertEquals(Route.State.STARTING, route());

        preview.failed(1, "x", null);
        assertEquals(Route.State.FAILED, route());

        access = false;
        assertEquals(Route.State.DENIED, route());
    }

    private Route.State route() {
        var previews = proxy(PreviewRepository.class, "findLatest", Optional.of(preview));
        var visits = new VisitRepository() {
            @Override
            public void create(byte[] ticket, Visit visit, Instant expires) {}

            @Override
            public boolean enter(byte[] ticket, WorkItemId workItemId, byte[] cookie, Instant now) {
                return false;
            }

            @Override
            public Optional<Visit> find(byte[] cookie, WorkItemId workItemId) {
                return Optional.of(new Visit(Fakes.WORK, "ann", "session"));
            }

            @Override
            public boolean firstSight(byte[] cookie, int generation) {
                return true;
            }
        };
        var allowed = access ? ProjectAccess.EVERY : new ProjectAccess(false, java.util.Set.of());
        var projects = proxy(Projects.class, "accessOf", allowed);
        var handler =
                new RouteVisitCommandHandler(previews, visits, _ -> user, projects, fakes.workItems());
        return ((Route) handler.handle(new RouteVisitCommand(Fakes.WORK, "cookie")).getResponse()).state();
    }

    private static <T> T proxy(Class<T> type, String name, Object answer) {
        return type.cast(Proxy.newProxyInstance(
                type.getClassLoader(), new Class<?>[] {type}, (_, method, _) -> {
                    if (method.getName().equals(name)) {
                        return answer;
                    }
                    throw new UnsupportedOperationException(method.getName());
                }));
    }
}
