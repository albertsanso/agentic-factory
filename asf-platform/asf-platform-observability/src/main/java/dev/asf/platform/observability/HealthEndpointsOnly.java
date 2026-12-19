package dev.asf.platform.observability;

import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.core.Ordered;

/**
 * Lets a server answer liveness and readiness, and nothing else. A process with an API has it on its management
 * port; the agent worker, which has no API, on its only one.
 */
public final class HealthEndpointsOnly {

    private static final Set<String> PATHS = Set.of("/actuator/health/liveness", "/actuator/health/readiness");

    private HealthEndpointsOnly() {}

    public static FilterRegistrationBean<Filter> filter() {
        var registration = new FilterRegistrationBean<Filter>((request, response, chain) -> {
            var http = (HttpServletRequest) request;
            if (PATHS.contains(http.getRequestURI()) && http.getMethod().equals("GET")) {
                chain.doFilter(request, response);
            } else {
                ((HttpServletResponse) response).setStatus(HttpServletResponse.SC_NOT_FOUND);
            }
        });
        registration.setOrder(Ordered.LOWEST_PRECEDENCE);
        return registration;
    }
}
