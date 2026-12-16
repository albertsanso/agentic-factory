package dev.asf.platform.observability;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;

/** A span that is current on this thread until it is closed, on the same thread. */
public final class OpenSpan implements AutoCloseable {

    private final Span span;
    private final Scope scope;
    private final ObservationRegistry observations;
    private final Observation.Scope interrupted;

    OpenSpan(Span span, Context context, ObservationRegistry observations) {
        this.span = span;
        this.observations = observations;
        // An observation that is running, such as that of the request being served, would otherwise be the
        // parent of the calls made here, instead of this span.
        this.interrupted = observations.getCurrentObservationScope();
        observations.setCurrentObservationScope(null);
        this.scope = context.with(span).makeCurrent();
    }

    public <T> OpenSpan set(AttributeKey<T> key, T value) {
        span.setAttribute(key, value);
        return this;
    }

    /** Only the kind of the failure: its message may hold content. */
    public void fail(Throwable failure) {
        span.setStatus(StatusCode.ERROR, failure.getClass().getSimpleName());
    }

    public void fail() {
        span.setStatus(StatusCode.ERROR);
    }

    @Override
    public void close() {
        scope.close();
        observations.setCurrentObservationScope(interrupted);
        span.end();
    }
}
