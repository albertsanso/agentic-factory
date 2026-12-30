package dev.asf.changedelivery.github;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/**
 * The identity of the factory on GitHub. It signs a short JWT with the private key of the App, finds where the App
 * is installed and asks for a token that can do only what delivery needs, in one repository. GitHub lets that token
 * expire after an hour; it is not kept.
 */
public class GitHubApp {

    /** What a token can do to deliver: write the branch and the pull request. */
    static final Map<String, String> DELIVERY_PERMISSIONS = Map.of("contents", "write", "pull_requests", "write");

    /**
     * The only rights that a token gets: those of delivery, and reading what follows a pull request: its checks,
     * their commit statuses and the logs of Actions.
     */
    static final Map<String, String> PERMISSIONS = Map.of(
            "contents", "write",
            "pull_requests", "write",
            "checks", "read",
            "statuses", "read",
            "actions", "read");

    /** The one right of the token that runs a build again. It is asked for alone, and used for nothing else. */
    static final Map<String, String> RERUN_PERMISSIONS = Map.of("actions", "write");

    /** The one right of the token that reads deployments, asked for alone for the same reason. */
    static final Map<String, String> DEPLOYMENT_PERMISSIONS = Map.of("deployments", "read");

    private final String appId;
    private final PrivateKey key;
    private final GitHubHttp http;
    private final JsonMapper json;
    private final Clock clock;

    private volatile String login;

    GitHubApp(String appId, PrivateKey key, GitHubHttp http, JsonMapper json, Clock clock) {
        this.appId = appId;
        this.key = key;
        this.http = http;
        this.json = json;
        this.clock = clock;
    }

    /** Valid for nine minutes, with a minute allowed for clocks that differ. */
    String jwt() {
        var now = clock.instant();
        var header = base64("{\"alg\":\"RS256\",\"typ\":\"JWT\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var payload = base64(json.writeValueAsBytes(Map.of(
                "iat", now.minusSeconds(60).getEpochSecond(),
                "exp", now.plusSeconds(9 * 60).getEpochSecond(),
                "iss", appId)));
        var signed = header + "." + payload;
        try {
            var signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(key);
            signature.update(signed.getBytes(StandardCharsets.US_ASCII));
            return signed + "." + base64(signature.sign());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("The JWT of the GitHub App cannot be signed", e);
        }
    }

    /** The login of the account under which the App acts, asked for once. */
    String botLogin() {
        var known = login;
        if (known != null) {
            return known;
        }
        var jwt = jwt();
        var response = http.send("GET", "/app", jwt, null);
        if (!response.ok()) {
            throw http.failure(response, "read the GitHub App", jwt);
        }
        var slug = response.body().path("slug").asString(null);
        if (slug == null) {
            throw new TransientDeliveryException("GitHub answered without the name of the App");
        }
        login = slug + "[bot]";
        return login;
    }

    /** A credential for {@code repository} ({@code owner/name}) alone. */
    public GitHubCredential installationToken(String repository) {
        var jwt = jwt();
        var tokens = tokens(repository, jwt);
        var created = create(repository, tokens, jwt, PERMISSIONS);
        if (created.status() == 422) {
            // The installation has not accepted the permissions to read checks: delivery needs no more than its own.
            created = create(repository, tokens, jwt, DELIVERY_PERMISSIONS);
        }
        return credential(repository, created, jwt);
    }

    /** A credential that can only run builds again, or empty if the installation did not accept that right. */
    java.util.Optional<GitHubCredential> rerunToken(String repository) {
        return tokenOf(repository, RERUN_PERMISSIONS);
    }

    /** A credential that can only read deployments, or empty if the installation did not accept that right. */
    java.util.Optional<GitHubCredential> deploymentToken(String repository) {
        return tokenOf(repository, DEPLOYMENT_PERMISSIONS);
    }

    private java.util.Optional<GitHubCredential> tokenOf(String repository, Map<String, String> permissions) {
        var jwt = jwt();
        var created = create(repository, tokens(repository, jwt), jwt, permissions);
        return created.status() == 422
                ? java.util.Optional.empty()
                : java.util.Optional.of(credential(repository, created, jwt));
    }

    private String tokens(String repository, String jwt) {
        var installation = http.send("GET", "/repos/" + repository + "/installation", jwt, null);
        if (!installation.ok()) {
            throw http.failure(installation, "find the installation of the GitHub App on " + repository, jwt);
        }
        return "/app/installations/" + installation.body().path("id").asLong() + "/access_tokens";
    }

    private GitHubHttp.Response create(
            String repository, String tokens, String jwt, Map<String, String> permissions) {
        var name = repository.substring(repository.indexOf('/') + 1);
        return http.send("POST", tokens, jwt, Map.of("repositories", List.of(name), "permissions", permissions));
    }

    private GitHubCredential credential(String repository, GitHubHttp.Response created, String jwt) {
        if (!created.ok()) {
            throw http.failure(created, "create a token for " + repository, jwt);
        }
        var token = created.body().path("token").asString(null);
        if (token == null) {
            throw new TransientDeliveryException("GitHub answered without a token for " + repository);
        }
        var expires = created.body().path("expires_at").asString(null);
        return new GitHubCredential(token, expires == null ? null : Instant.parse(expires));
    }

    private static String base64(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
