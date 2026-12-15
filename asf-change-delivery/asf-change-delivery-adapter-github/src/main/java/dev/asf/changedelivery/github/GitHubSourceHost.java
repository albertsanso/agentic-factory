package dev.asf.changedelivery.github;

import dev.asf.changedelivery.core.domain.port.Credential;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** GitHub as the {@link SourceHost}: the credential of the App, and pull requests through the REST API. */
public class GitHubSourceHost implements SourceHost {

    private final GitHubApp app;
    private final GitHubHttp http;

    GitHubSourceHost(GitHubApp app, GitHubHttp http) {
        this.app = app;
        this.http = http;
    }

    /** Reads the key of the App from {@code keyFile}. */
    public static GitHubSourceHost create(String apiUrl, String appId, Path keyFile, Clock clock) {
        String pem;
        try {
            pem = Files.readString(keyFile);
        } catch (java.io.IOException e) {
            throw new IllegalArgumentException("The key of the GitHub App cannot be read: " + keyFile, e);
        }
        return create(apiUrl, appId, PemKeys.privateKey(pem), clock);
    }

    public static GitHubSourceHost create(String apiUrl, String appId, java.security.PrivateKey key, Clock clock) {
        var json = JsonMapper.builder().build();
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        var http = new GitHubHttp(apiUrl, client, json, Duration.ofSeconds(30));
        return new GitHubSourceHost(new GitHubApp(appId, key, http, json, clock), http);
    }

    @Override
    public Credential credential(String repository) {
        return app.installationToken(repository);
    }

    @Override
    public String defaultBranch(Credential credential, String repository) {
        var token = token(credential);
        var response = http.send("GET", "/repos/" + repository, token, null);
        if (!response.ok()) {
            throw http.failure(response, "read " + repository, token);
        }
        return response.body().path("default_branch").asString("main");
    }

    @Override
    public PullRequest openPullRequest(
            Credential credential, String repository, String branch, String base, String title, String body) {
        var token = token(credential);
        var existing = find(repository, branch, "all", token);
        if (existing != null) {
            return existing;
        }
        var request = new LinkedHashMap<String, Object>();
        request.put("title", title);
        request.put("head", branch);
        request.put("base", base);
        request.put("body", body);
        request.put("draft", false);
        var created = http.send("POST", "/repos/" + repository + "/pulls", token, request);
        if (created.ok()) {
            return pullRequest(created.body());
        }
        if (created.status() == 422) {
            // Opened by a delivery that crashed after it, or at the same time.
            var raced = find(repository, branch, "all", token);
            if (raced != null) {
                return raced;
            }
        }
        throw http.failure(created, "open a pull request for " + branch + " in " + repository, token);
    }

    @Override
    public void withdraw(Credential credential, String repository, String branch) {
        var token = token(credential);
        for (var node : list(repository, branch, "open", token)) {
            var closed = http.send(
                    "PATCH", "/repos/" + repository + "/pulls/" + node.path("number").asInt(), token,
                    java.util.Map.of("state", "closed"));
            if (!closed.ok()) {
                throw http.failure(closed, "close the pull request of " + branch + " in " + repository, token);
            }
        }
        var deleted = http.send("DELETE", "/repos/" + repository + "/git/refs/heads/" + branch, token, null);
        // Already gone: 404, or 422 for a reference that does not exist.
        if (!deleted.ok() && deleted.status() != 404 && deleted.status() != 422) {
            throw http.failure(deleted, "delete the branch " + branch + " in " + repository, token);
        }
    }

    private PullRequest find(String repository, String branch, String state, String token) {
        for (var node : list(repository, branch, state, token)) {
            return pullRequest(node);
        }
        return null;
    }

    private Iterable<JsonNode> list(String repository, String branch, String state, String token) {
        var owner = repository.substring(0, repository.indexOf('/'));
        var head = URLEncoder.encode(owner + ":" + branch, StandardCharsets.UTF_8);
        var response = http.send(
                "GET", "/repos/" + repository + "/pulls?head=" + head + "&state=" + state + "&per_page=10", token, null);
        if (!response.ok()) {
            throw http.failure(response, "look for the pull request of " + branch + " in " + repository, token);
        }
        return response.body() == null ? java.util.List.of() : response.body();
    }

    private static PullRequest pullRequest(JsonNode node) {
        return new PullRequest(node.path("number").asInt(), node.path("html_url").asString());
    }

    private static String token(Credential credential) {
        return ((GitHubCredential) credential).token();
    }
}
