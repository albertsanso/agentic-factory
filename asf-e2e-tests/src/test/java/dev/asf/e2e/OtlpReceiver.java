package dev.asf.e2e;

import com.google.protobuf.ByteString;
import com.sun.net.httpserver.HttpServer;
import io.opentelemetry.proto.collector.metrics.v1.ExportMetricsServiceRequest;
import io.opentelemetry.proto.collector.trace.v1.ExportTraceServiceRequest;
import io.opentelemetry.proto.common.v1.KeyValue;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/** A collector that takes traces and metrics over OTLP and HTTP, and keeps them as they came. */
class OtlpReceiver implements AutoCloseable {

    /** A span, with the name of the process that sent it. */
    record Span(
            String service,
            String name,
            String traceId,
            String spanId,
            String parentSpanId,
            Map<String, String> attributes) {}

    /** The value of one series of a sum, as last sent. */
    record Point(String metric, Map<String, String> attributes, double value) {}

    private final HttpServer server;
    private final List<byte[]> traces = new CopyOnWriteArrayList<>();
    private final List<byte[]> metrics = new CopyOnWriteArrayList<>();

    OtlpReceiver() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            var body = exchange.getRequestBody().readAllBytes();
            switch (exchange.getRequestURI().getPath()) {
                case "/v1/traces" -> traces.add(body);
                case "/v1/metrics" -> metrics.add(body);
                default -> {}
            }
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    List<Span> spans() {
        var spans = new ArrayList<Span>();
        for (var body : traces) {
            for (var resource : parseTraces(body).getResourceSpansList()) {
                var service = attributes(resource.getResource().getAttributesList()).get("service.name");
                for (var scope : resource.getScopeSpansList()) {
                    for (var span : scope.getSpansList()) {
                        spans.add(new Span(
                                service,
                                span.getName(),
                                hex(span.getTraceId()),
                                hex(span.getSpanId()),
                                hex(span.getParentSpanId()),
                                attributes(span.getAttributesList())));
                    }
                }
            }
        }
        return spans;
    }

    /** The sums, latest first: they are cumulative, so the first of a series holds its total. */
    List<Point> sums() {
        var points = new ArrayList<Point>();
        for (var body : metrics.reversed()) {
            for (var resource : parseMetrics(body).getResourceMetricsList()) {
                for (var scope : resource.getScopeMetricsList()) {
                    for (var metric : scope.getMetricsList()) {
                        for (var point : metric.getSum().getDataPointsList()) {
                            points.add(new Point(
                                    metric.getName(),
                                    attributes(point.getAttributesList()),
                                    point.hasAsInt() ? point.getAsInt() : point.getAsDouble()));
                        }
                    }
                }
            }
        }
        return points;
    }

    /** Whether anything received holds this text, in a name, an attribute, an event or anywhere else. */
    boolean received(String text) {
        var bytes = new String(text.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
        return java.util.stream.Stream.concat(traces.stream(), metrics.stream())
                .anyMatch(body -> new String(body, StandardCharsets.ISO_8859_1).contains(bytes));
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private static ExportTraceServiceRequest parseTraces(byte[] body) {
        try {
            return ExportTraceServiceRequest.parseFrom(body);
        } catch (com.google.protobuf.InvalidProtocolBufferException e) {
            throw new IllegalStateException("Not a trace request", e);
        }
    }

    private static ExportMetricsServiceRequest parseMetrics(byte[] body) {
        try {
            return ExportMetricsServiceRequest.parseFrom(body);
        } catch (com.google.protobuf.InvalidProtocolBufferException e) {
            throw new IllegalStateException("Not a metrics request", e);
        }
    }

    private static Map<String, String> attributes(List<KeyValue> attributes) {
        return attributes.stream()
                .collect(Collectors.toMap(KeyValue::getKey, a -> a.getValue().getStringValue(), (a, _) -> a));
    }

    private static String hex(ByteString id) {
        return HexFormat.of().formatHex(id.toByteArray());
    }
}
