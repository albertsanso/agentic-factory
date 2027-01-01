package dev.asf.operations.prometheus;

import dev.asf.operations.core.Comparison;
import dev.asf.operations.core.TelemetryRefused;
import dev.asf.operations.core.TelemetryUnavailable;
import dev.asf.operations.core.domain.port.Telemetry;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** The range queries of the HTTP API of Prometheus. A query must give one series or none. */
public class PrometheusTelemetry implements Telemetry {

    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final RestClient http;

    /** {@code token} is sent as a bearer token, or null for a server without one. */
    public PrometheusTelemetry(String url, String token) {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
        factory.setReadTimeout(TIMEOUT);
        var builder = RestClient.builder().requestFactory(factory).baseUrl(url);
        if (token != null) {
            builder.defaultHeader("Authorization", "Bearer " + token);
        }
        http = builder.build();
    }

    @Override
    public List<Double> samples(String query, Instant from, Instant to) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("query", query);
        form.add("start", Long.toString(from.getEpochSecond()));
        form.add("end", Long.toString(to.getEpochSecond()));
        form.add("step", Long.toString(Comparison.STEP.toSeconds()));
        String body;
        try {
            body = http.post()
                    .uri("/api/v1/query_range")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(String.class);
        } catch (HttpClientErrorException.BadRequest | HttpClientErrorException.UnprocessableContent e) {
            throw new TelemetryRefused("The telemetry server refused a query with status "
                    + e.getStatusCode().value());
        } catch (RestClientException e) {
            // Without the cause's words, which can hold the address with what is in it.
            throw new TelemetryUnavailable("The telemetry server could not be read", e);
        }
        return values(body);
    }

    private static List<Double> values(String body) {
        try {
            var series = JSON.readTree(body).path("data").path("result");
            if (!series.isArray()) {
                throw new TelemetryRefused("The telemetry server gave no result");
            }
            if (series.size() > 1) {
                throw new TelemetryRefused("A query must give one series, and gave " + series.size());
            }
            var values = new ArrayList<Double>();
            if (!series.isEmpty()) {
                series.get(0).path("values").forEach(pair -> {
                    var value = number(pair.path(1).asString(""));
                    if (value != null) {
                        values.add(value);
                    }
                });
            }
            return values;
        } catch (JacksonException e) {
            throw new TelemetryRefused("The telemetry server gave no JSON");
        }
    }

    /** Null for what is no finite number, such as NaN of a division by zero. */
    private static Double number(String text) {
        try {
            var value = Double.parseDouble(text);
            return Double.isFinite(value) ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
