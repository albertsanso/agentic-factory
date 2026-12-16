package dev.asf.platform.observability;

import io.opentelemetry.api.baggage.Baggage;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.context.Context;
import io.opentelemetry.sdk.trace.ReadWriteSpan;
import io.opentelemetry.sdk.trace.ReadableSpan;
import io.opentelemetry.sdk.trace.SpanProcessor;
import java.util.List;

/** Puts what the baggage says about a run on every span, also on those of HTTP requests. */
class RunAttributes implements SpanProcessor {

    static final List<AttributeKey<String>> KEYS = List.of(
            Telemetry.WORK_ITEM_ID,
            Telemetry.RUN_ID,
            Telemetry.RUN_ATTEMPT,
            Telemetry.STAGE,
            Telemetry.AGENT_ROLE);

    @Override
    public void onStart(Context parent, ReadWriteSpan span) {
        var baggage = Baggage.fromContext(parent);
        if (baggage.isEmpty()) {
            baggage = Baggage.current();
        }
        for (var key : KEYS) {
            var value = baggage.getEntryValue(key.getKey());
            if (value != null) {
                span.setAttribute(key, value);
            }
        }
    }

    @Override
    public boolean isStartRequired() {
        return true;
    }

    @Override
    public void onEnd(ReadableSpan span) {}

    @Override
    public boolean isEndRequired() {
        return false;
    }
}
