package dev.asf.platform.observability;

import dev.asf.platform.kernel.RunId;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import io.opentelemetry.sdk.common.InstrumentationScopeInfo;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.data.EventData;
import io.opentelemetry.sdk.trace.data.LinkData;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.data.StatusData;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import java.time.Instant;
import java.util.List;

/**
 * Writes the span of a run or of an attempt after it has ended. A live span cannot choose its own ID, so these
 * are built as finished span data and handed to the exporter. The only class that does so with the SDK's types.
 */
public class FinishedSpans {

    private final SpanExporter exporter;
    private final Resource resource;

    public FinishedSpans(SpanExporter exporter, Resource resource) {
        this.exporter = exporter;
        this.resource = resource;
    }

    /** The first span of the trace of the run. */
    public void run(RunId run, Instant start, Instant end, boolean failed, Attributes attributes) {
        export(Telemetry.RUN_SPAN, run, RunTrace.runSpanId(run), null, start, end, failed, attributes);
    }

    public void attempt(RunId run, int attempt, Instant start, Instant end, boolean failed, Attributes attributes) {
        export(
                Telemetry.ATTEMPT_SPAN,
                run,
                RunTrace.attemptSpanId(run, attempt),
                RunTrace.runSpanId(run),
                start,
                end,
                failed,
                attributes);
    }

    private void export(
            String name,
            RunId run,
            String spanId,
            String parentSpanId,
            Instant start,
            Instant end,
            boolean failed,
            Attributes attributes) {
        var traceId = RunTrace.traceId(run);
        var span = new Finished(
                name,
                context(traceId, spanId),
                parentSpanId == null ? SpanContext.getInvalid() : context(traceId, parentSpanId),
                resource,
                nanos(start),
                nanos(end),
                failed ? StatusData.error() : StatusData.unset(),
                attributes);
        // Does not wait: the exporter sends in the background.
        exporter.export(List.of(span));
    }

    private static SpanContext context(String traceId, String spanId) {
        return SpanContext.create(traceId, spanId, TraceFlags.getSampled(), TraceState.getDefault());
    }

    private static long nanos(Instant instant) {
        return instant.getEpochSecond() * 1_000_000_000L + instant.getNano();
    }

    @SuppressWarnings("deprecation")
    private record Finished(
            String name,
            SpanContext spanContext,
            SpanContext parentSpanContext,
            Resource resource,
            long startEpochNanos,
            long endEpochNanos,
            StatusData status,
            Attributes attributes)
            implements SpanData {

        @Override
        public String getName() {
            return name;
        }

        @Override
        public SpanKind getKind() {
            return SpanKind.INTERNAL;
        }

        @Override
        public SpanContext getSpanContext() {
            return spanContext;
        }

        @Override
        public SpanContext getParentSpanContext() {
            return parentSpanContext;
        }

        @Override
        public StatusData getStatus() {
            return status;
        }

        @Override
        public long getStartEpochNanos() {
            return startEpochNanos;
        }

        @Override
        public Attributes getAttributes() {
            return attributes;
        }

        @Override
        public List<EventData> getEvents() {
            return List.of();
        }

        @Override
        public List<LinkData> getLinks() {
            return List.of();
        }

        @Override
        public long getEndEpochNanos() {
            return endEpochNanos;
        }

        @Override
        public boolean hasEnded() {
            return true;
        }

        @Override
        public int getTotalRecordedEvents() {
            return 0;
        }

        @Override
        public int getTotalRecordedLinks() {
            return 0;
        }

        @Override
        public int getTotalAttributeCount() {
            return attributes.size();
        }

        @Override
        public io.opentelemetry.sdk.common.InstrumentationLibraryInfo getInstrumentationLibraryInfo() {
            return io.opentelemetry.sdk.common.InstrumentationLibraryInfo.create(Telemetry.SCOPE, null);
        }

        @Override
        public InstrumentationScopeInfo getInstrumentationScopeInfo() {
            return InstrumentationScopeInfo.create(Telemetry.SCOPE);
        }

        @Override
        public Resource getResource() {
            return resource;
        }
    }
}
