package dev.asf.agentexecution.client;

import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.platform.kernel.RunId;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

public class HttpRunAccess implements RunAccess {

    private final RestClient http;

    public HttpRunAccess(RestClient http) {
        this.http = http;
    }

    @Override
    public Optional<RunGrant> find(String token) {
        return Optional.ofNullable(http.post()
                .uri("/run-grants")
                .body(Map.of("token", token))
                .retrieve()
                .body(RunGrant.class));
    }

    @Override
    public boolean openWorkspace(RunId runId, int attempt) {
        return http.put()
                .uri("/runs/{id}/attempts/{attempt}/workspace", runId, attempt)
                .retrieve()
                .onStatus(HttpStatus.CONFLICT::equals, (_, _) -> {})
                .toBodilessEntity()
                .getStatusCode()
                .is2xxSuccessful();
    }
}
