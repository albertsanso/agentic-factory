package dev.asf.platform.observability;

import io.micrometer.observation.ObservationPredicate;
import io.micrometer.observation.ObservationRegistry;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.SpanProcessor;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.micrometer.tracing.opentelemetry.autoconfigure.SpanExporters;
import org.springframework.context.annotation.Bean;
import org.springframework.http.client.observation.ClientRequestObservationContext;
import org.springframework.http.server.observation.ServerRequestObservationContext;

@AutoConfiguration
public class ObservabilityAutoConfiguration {

    /** Around every exporter that Boot sends live spans to, so that none leaves with a message of a failure. */
    @Bean
    static BeanPostProcessor exportersWithoutMessages() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                if (bean instanceof SpanExporters exporters) {
                    var wrapped = exporters.list().stream()
                            .<SpanExporter>map(WithoutMessages::new)
                            .toList();
                    return (SpanExporters) () -> wrapped;
                }
                return bean;
            }
        };
    }

    @Bean
    SpanProcessor runAttributes() {
        return new RunAttributes();
    }

    @Bean
    @ConditionalOnMissingBean
    Spans factorySpans(ObjectProvider<OpenTelemetry> telemetry, ObjectProvider<ObservationRegistry> observations) {
        return new Spans(
                telemetry.getIfAvailable(OpenTelemetry::noop),
                observations.getIfAvailable(ObservationRegistry::create));
    }

    @Bean
    @ConditionalOnMissingBean
    FinishedSpans finishedSpans(ObjectProvider<SpanExporter> exporters, ObjectProvider<Resource> resource) {
        return new FinishedSpans(
                SpanExporter.composite(exporters.orderedStream().toList()),
                resource.getIfAvailable(Resource::getDefault));
    }

    /** Health checks and the polling for runs would make up most traces, and say nothing. */
    @Bean
    ObservationPredicate withoutPolling() {
        return (_, context) -> {
            var path = switch (context) {
                case ServerRequestObservationContext server -> server.getCarrier().getRequestURI();
                case ClientRequestObservationContext client ->
                    client.getCarrier() == null ? null : client.getCarrier().getURI().getPath();
                default -> null;
            };
            return path == null || !(path.startsWith("/actuator") || path.equals("/runs/claim"));
        };
    }
}
