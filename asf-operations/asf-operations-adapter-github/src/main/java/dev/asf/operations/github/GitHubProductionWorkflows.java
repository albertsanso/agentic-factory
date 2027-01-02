package dev.asf.operations.github;

import dev.asf.operations.core.WorkflowOutcomeUnknown;
import dev.asf.operations.core.WorkflowRefused;
import dev.asf.operations.core.domain.port.ProductionWorkflows;
import dev.asf.platform.github.GitHubApp;
import dev.asf.platform.github.GitHubHttp;
import dev.asf.platform.github.PemKeys;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/**
 * Starts a {@code workflow_dispatch} with a token that has the right to Actions and nothing else. Repositories are
 * {@code owner/name}.
 */
public class GitHubProductionWorkflows implements ProductionWorkflows {

    private static final Map<String, String> PERMISSIONS = Map.of("actions", "write");

    private final GitHubApp app;
    private final GitHubHttp http;

    public GitHubProductionWorkflows(GitHubApp app, GitHubHttp http) {
        this.app = app;
        this.http = http;
    }

    public static GitHubProductionWorkflows create(String apiUrl, String appId, String keyPem, Clock clock) {
        var json = JsonMapper.builder().build();
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        var http = new GitHubHttp(apiUrl, client, json, Duration.ofSeconds(30), "asf-operations");
        return new GitHubProductionWorkflows(
                new GitHubApp(appId, PemKeys.privateKey(keyPem), http, json, clock), http);
    }

    @Override
    public Start prepare(String repository) {
        var token = app.tokenIfAccepted(repository, PERMISSIONS)
                .orElseThrow(() -> new WorkflowRefused("The GitHub App may not start workflows of " + repository
                        + ". Give it the permission Actions read and write and accept it in the installation."))
                .value();
        return (workflow, ref, inputs) -> dispatch(repository, token, workflow, ref, inputs);
    }

    private void dispatch(String repository, String token, String workflow, String ref, Map<String, String> inputs) {
        GitHubHttp.Response response;
        try {
            response = http.send(
                    "POST",
                    "/repos/" + repository + "/actions/workflows/" + workflow + "/dispatches",
                    token,
                    Map.of("ref", ref, "inputs", inputs));
        } catch (RuntimeException e) {
            throw new WorkflowOutcomeUnknown("GitHub did not answer the request to start the workflow.", e);
        }
        if (response.ok()) {
            return;
        }
        var status = response.status();
        if (status == 401 || status == 404 || status == 422 || status == 403 && !GitHubHttp.rateLimited(response)) {
            throw new WorkflowRefused("GitHub refused to start " + workflow + " of " + repository
                    + " with the status " + status + ".");
        }
        throw new WorkflowOutcomeUnknown(
                "GitHub answered the request to start the workflow with the status " + status + ".", null);
    }
}
