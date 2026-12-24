package dev.asf.orchestrator.dbos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import dev.asf.agentexecution.api.RunApi;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.governance.api.GateApi;
import dev.asf.platform.observability.Spans;
import dev.asf.platform.observability.Telemetry;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.dbos.transact.DBOS;
import io.micrometer.observation.ObservationRegistry;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import java.util.UUID;
import org.albertsanso.commons.query.QueryBus;
import org.junit.jupiter.api.Test;

class TransitionTracesTest {

    @Test
    void aTransitionHasATraceOfItsOwnThatNamesItsWorkItem() {
        var exporter = InMemorySpanExporter.create();
        var spans = new Spans(
                OpenTelemetrySdk.builder()
                        .setTracerProvider(SdkTracerProvider.builder()
                                .addSpanProcessor(SimpleSpanProcessor.create(exporter))
                                .build())
                        .build(),
                ObservationRegistry.create());
        var workflow = new DeliveryWorkflow(
                mock(DBOS.class),
                mock(QueryBus.class),
                mock(WorkItemApi.class),
                mock(RunApi.class),
                mock(Workflows.class),
                mock(GateApi.class),
                mock(ChangeDeliveryApi.class),
                mock(dev.asf.quality.api.VerificationApi.class),
                mock(dev.asf.agentexecution.api.StageResults.class),
                mock(dev.asf.workmanagement.api.TaskApi.class),
                spans);
        var workItem = UUID.randomUUID().toString();

        workflow.cancelled(UUID.randomUUID().toString(), workItem);

        var span = exporter.getFinishedSpanItems().getFirst();
        assertEquals("workflow transition cancelled", span.getName());
        assertEquals(workItem, span.getAttributes().get(Telemetry.WORK_ITEM_ID));
    }
}
