package dev.asf.platform.observability;

import dev.asf.platform.kernel.RunId;
import io.micrometer.observation.ObservationRegistry;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.baggage.Baggage;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Context;

/** Opens the spans of the factory. */
public final class Spans {

    private final Tracer tracer;
    private final ObservationRegistry observations;

    public Spans(OpenTelemetry telemetry, ObservationRegistry observations) {
        this.tracer = telemetry.getTracer(Telemetry.SCOPE);
        this.observations = observations;
    }

    /** For tests and processes without telemetry. */
    public static Spans none() {
        return new Spans(OpenTelemetry.noop(), ObservationRegistry.create());
    }

    /** A child of what is current, or the first span of a trace of its own. */
    public OpenSpan open(String name) {
        var context = Context.current();
        return new OpenSpan(tracer.spanBuilder(name).setParent(context).startSpan(), context, observations);
    }

    /**
     * A span in the trace of a run that is only known by its ID: its parent is the span of the attempt, which the
     * control plane writes when the attempt has ended. Everything below it, also in the processes that it calls,
     * names the run and its work item.
     */
    public OpenSpan openInAttempt(String name, RunId run, int attempt, RunIdentity identity) {
        var parent = SpanContext.createFromRemoteParent(
                RunTrace.traceId(run),
                RunTrace.attemptSpanId(run, attempt),
                TraceFlags.getSampled(),
                TraceState.getDefault());
        var baggage = Baggage.builder()
                .put(Telemetry.WORK_ITEM_ID.getKey(), identity.workItemId())
                .put(Telemetry.RUN_ID.getKey(), run.value().toString())
                .put(Telemetry.RUN_ATTEMPT.getKey(), Integer.toString(attempt))
                .put(Telemetry.STAGE.getKey(), identity.stage())
                .put(Telemetry.AGENT_ROLE.getKey(), identity.agentRole())
                .build();
        var context = Context.root().with(Span.wrap(parent)).with(baggage);
        // Current while the span starts, so that it is tagged like those below it. Closed before the span becomes
        // current: scopes closed out of order leave this context on the thread, where a pooled thread hands it to the
        // next request.
        Span span;
        try (var _ = context.makeCurrent()) {
            span = tracer.spanBuilder(name).setParent(context).startSpan();
        }
        return new OpenSpan(span, context, observations);
    }
}
