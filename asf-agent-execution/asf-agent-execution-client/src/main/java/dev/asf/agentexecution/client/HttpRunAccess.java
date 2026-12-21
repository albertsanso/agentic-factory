package dev.asf.agentexecution.client;

import org.springframework.http.MediaType;
import java.util.Objects;
import dev.asf.platform.kernel.Patch;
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
                .accept(MediaType.APPLICATION_OCTET_STREAM, MediaType.APPLICATION_PROBLEM_JSON)
                .retrieve()
                .onStatus(HttpStatus.CONFLICT::equals, (_, _) -> {
                    throw new RunNotHeldException("The token does not belong to attempt %d of run %s".formatted(attempt, runId));
                })
                .toEntity(byte[].class);
        // The status tells whether there is a change: the patch of a change may be empty, and so the body null.
        if (response.getStatusCode() == HttpStatus.NO_CONTENT) {
            return Optional.empty();
        }
        var headers = response.getHeaders();
        var body = response.getBody();
        return Optional.of(new CodeChange(
                Objects.requireNonNull(headers.getFirst("X-Base-Commit"), "X-Base-Commit is missing"),
                Patch.of(body == null ? new byte[0] : body),
                Boolean.parseBoolean(headers.getFirst("X-Three-Way"))));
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
