package dev.asf.platform.observability;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Set;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;

/**
 * Whether another process of the factory answers on its API. It asks with {@code TRACE}, which the web server
 * refuses by itself: an answer without a token, and without a warning in the log of the other process.
 */
public class Answers implements HealthIndicator {

    /** What a proxy in front of a process answers when the process is not there. */
    private static final Set<Integer> GATEWAY_FAILURES = Set.of(502, 503, 504);

    private static final Duration TIMEOUT = Duration.ofSeconds(2);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    private final URI process;

    public Answers(URI process) {
        this.process = process;
    }

    @Override
    public Health health() {
        var request = HttpRequest.newBuilder(process)
                .method("TRACE", HttpRequest.BodyPublishers.noBody())
                .timeout(TIMEOUT)
                .build();
        try {
            var status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            return GATEWAY_FAILURES.contains(status) ? Health.down().build() : Health.up().build();
        } catch (IOException e) {
            return Health.down().build();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Health.down().build();
        }
    }
}
