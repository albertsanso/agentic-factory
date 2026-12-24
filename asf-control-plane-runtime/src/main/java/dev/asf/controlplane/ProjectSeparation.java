package dev.asf.controlplane;

import dev.asf.governance.core.application.findworkitemofgate.FindWorkItemOfGateQuery;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.api.WorkItemApi;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Keeps the work of a project from those who have no access to it, for everything below {@code /work-items/{id}},
 * {@code /gates/{id}} and {@code /projects/{key}/}, whatever the method and whichever context answers.
 * {@code /projects/{key}} itself has a check of its own.
 *
 * <p>It does not answer itself. It gives the controller an ID or a key that nothing has, so that the caller gets exactly what
 * they get for work that does not exist, and nothing can change. What lists work filters by itself, and
 * {@code SeparationTest} names every operation that is not covered here.
 */
final class ProjectSeparation implements WebMvcConfigurer, HandlerInterceptor {

    static final String WORK_ITEMS = "/work-items/{id}";
    static final String GATES = "/gates/{id}";
    /** Everything below it, and not the path itself. */
    static final String PROJECTS = "/projects/{key}";

    /** A key that no project can have. */
    private static final String NO_PROJECT = "-";

    private final Projects projects;
    private final WorkItemApi workItems;
    private final QueryBus queries;

    ProjectSeparation(Projects projects, WorkItemApi workItems, QueryBus queries) {
        this.projects = projects;
        this.workItems = workItems;
        this.queries = queries;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this)
                .addPathPatterns(WORK_ITEMS, WORK_ITEMS + "/**", GATES, GATES + "/**", PROJECTS + "/*/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE) instanceof Map<?, ?> variables)) {
            return true;
        }
        if (pattern(request).startsWith(PROJECTS)) {
            if (variables.get("key") instanceof String key
                    && !projects.accessOf(request.getUserPrincipal().getName()).allows(key)) {
                replace(request, variables, "key", NO_PROJECT);
            }
        } else if (variables.get("id") instanceof String text
                && uuid(text).filter(id -> !allowed(request, id)).isPresent()) {
            replace(request, variables, "id", UUID.randomUUID().toString());
        }
        return true;
    }

    private static void replace(HttpServletRequest request, Map<?, ?> variables, String name, String value) {
        var replaced = new HashMap<Object, Object>(variables);
        replaced.put(name, value);
        request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, replaced);
    }

    /** Also true if there is nothing with this ID: the controller says so. */
    private boolean allowed(HttpServletRequest request, UUID id) {
        var workItemId = isGate(request) ? workItemOfGate(id) : Optional.of(new WorkItemId(id));
        return workItemId
                .flatMap(workItems::find)
                .map(workItem -> projects.accessOf(request.getUserPrincipal().getName())
                        .allows(workItem.project()))
                .orElse(true);
    }

    private static boolean isGate(HttpServletRequest request) {
        return pattern(request).startsWith(GATES);
    }

    private static String pattern(HttpServletRequest request) {
        return String.valueOf(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE));
    }

    private Optional<WorkItemId> workItemOfGate(UUID gateId) {
        DomainQueryResponse<WorkItemId> response = queries.push(new FindWorkItemOfGateQuery(gateId));
        return response.isSuccess() ? Optional.of(response.getResponse()) : Optional.empty();
    }

    /** Empty for what is no ID, which the controller refuses. */
    private static Optional<UUID> uuid(String text) {
        try {
            return Optional.of(UUID.fromString(text));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
