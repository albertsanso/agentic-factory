package dev.asf.platform.github;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import tools.jackson.databind.json.JsonMapper;

/**
 * The identity of the factory on GitHub. It signs a short JWT with the private key of the App, finds where the App
 * is installed and asks for a token that can do only what delivery needs, in one repository. GitHub lets that token
 * expire after an hour; it is not kept.
 */
public final class GitHubApp {

    /** The one right of the token that reads and writes issues, asked for alone. */
    static final Map<String, String> ISSUE_PERMISSIONS = Map.of("issues", "write");

    private final String appId;
    private final PrivateKey key;
    private final GitHubHttp http;
    private final JsonMapper json;
    private final Clock clock;

    private volatile String login;

    public GitHubApp(String appId, PrivateKey key, GitHubHttp http, JsonMapper json, Clock clock) {
        this.appId = appId;
        this.key = key;
        this.http = http;
        this.json = json;
        this.clock = clock;
    }

    /** Valid for nine minutes, with a minute allowed for clocks that differ. */
    public String jwt() {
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
    public String botLogin() {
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
            throw new GitHubUnavailable("GitHub answered without the name of the App");
        }
        login = slug + "[bot]";
        return login;
    }

    /**
     * A token for {@code repository} ({@code owner/name}) alone, with the rights of {@code wanted}, or with those of
     * {@code otherwise} if the installation did not accept all of the former.
     */
    public InstallationToken token(String repository, Map<String, String> wanted, Map<String, String> otherwise) {
        var jwt = jwt();
        var tokens = tokens(repository, jwt);
        var created = create(repository, tokens, jwt, wanted);
        if (created.status() == 422) {
            created = create(repository, tokens, jwt, otherwise);
        }
        return installationToken(repository, created, jwt);
    }

    /** A token with exactly these rights, or empty if the installation did not accept them. */
    public Optional<InstallationToken> tokenIfAccepted(String repository, Map<String, String> permissions) {
        var jwt = jwt();
        var created = create(repository, tokens(repository, jwt), jwt, permissions);
        return created.status() == 422
                ? Optional.empty()
                : Optional.of(installationToken(repository, created, jwt));
    }

    /** A token that can read and write the issues of the repository and nothing else. */
    public Optional<InstallationToken> issueToken(String repository) {
        return tokenIfAccepted(repository, ISSUE_PERMISSIONS);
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

    private InstallationToken installationToken(String repository, GitHubHttp.Response created, String jwt) {
        if (!created.ok()) {
            throw http.failure(created, "create a token for " + repository, jwt);
        }
        var token = created.body().path("token").asString(null);
        if (token == null) {
            throw new GitHubUnavailable("GitHub answered without a token for " + repository);
        }
        var expires = created.body().path("expires_at").asString(null);
        return new InstallationToken(token, expires == null ? null : Instant.parse(expires));
    }

    private static String base64(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
