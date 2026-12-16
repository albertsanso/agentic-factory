package dev.asf.platform.observability;

import java.util.LinkedHashMap;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * The settings that every process shares. Nothing is exported unless {@code ASF_OTLP_ENDPOINT} names a
 * collector. They come last, so a process or an operator can say otherwise.
 */
class ObservabilityDefaults implements EnvironmentPostProcessor {

    static final String ENDPOINT = "ASF_OTLP_ENDPOINT";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        var defaults = new LinkedHashMap<String, Object>();
        var endpoint = environment.getProperty(ENDPOINT, "").strip().replaceAll("/+$", "");
        defaults.put("management.otlp.metrics.export.enabled", !endpoint.isEmpty());
        if (!endpoint.isEmpty()) {
            defaults.put("management.opentelemetry.tracing.export.otlp.endpoint", endpoint + "/v1/traces");
            defaults.put("management.otlp.metrics.export.url", endpoint + "/v1/metrics");
        }
        // Logs stay where they are.
        defaults.put("management.logging.export.otlp.enabled", false);
        // Every run has its trace.
        defaults.put("management.tracing.sampling.probability", 1.0);
        defaults.put(
                "management.tracing.baggage.remote-fields",
                String.join(",", RunAttributes.KEYS.stream().map(key -> key.getKey()).toList()));
        // The outbox is polled twice a second: a trace for each poll would hide everything else.
        defaults.put("management.observations.enable.tasks.scheduled.execution", false);
        // Each step of the security filters would be a span of its own in every trace.
        defaults.put("management.observations.enable.spring.security", false);
        // Health: liveness and readiness, their status only.
        defaults.put("management.endpoints.web.exposure.include", "health");
        defaults.put("management.endpoints.web.discovery.enabled", false);
        defaults.put("management.endpoint.health.probes.enabled", true);
        defaults.put("management.endpoint.health.show-details", "never");
        defaults.put("management.endpoint.health.show-components", "never");
        environment.getPropertySources().addLast(new MapPropertySource("asfObservability", defaults));
    }
}
