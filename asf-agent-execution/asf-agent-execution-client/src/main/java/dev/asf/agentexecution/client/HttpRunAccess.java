package dev.asf.agentexecution.client;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.api.RunNotHeldException;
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
                        .body(RunGrant.class))
                .map(grant -> grant.withToken(token));
    }

    @Override
    public Optional<CodeChange> startingChange(String token, RunId runId, int attempt) {
        var response = http.post()
                .uri("/runs/{id}/attempts/{attempt}/start", runId, attempt)
                .body(Map.of("token", token))
                .retrieve()
                .onStatus(HttpStatus.CONFLICT::equals, (_, _) -> {
                    throw new RunNotHeldException("The token does not belong to attempt %d of run %s".formatted(attempt, runId));
                })
                .toEntity(CodeChange.class);
        return Optional.ofNullable(response.getBody());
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
