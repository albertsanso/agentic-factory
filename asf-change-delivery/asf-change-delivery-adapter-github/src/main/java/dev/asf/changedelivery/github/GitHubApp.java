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

    /** The only rights that a token gets. */
    static final Map<String, String> PERMISSIONS = Map.of("contents", "write", "pull_requests", "write");

    private final String appId;
    private final PrivateKey key;
    private final GitHubHttp http;
    private final JsonMapper json;
    private final Clock clock;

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

    /** A credential for {@code repository} ({@code owner/name}) alone. */
    public GitHubCredential installationToken(String repository) {
        var jwt = jwt();
        var installation = http.send("GET", "/repos/" + repository + "/installation", jwt, null);
        if (!installation.ok()) {
            throw http.failure(installation, "find the installation of the GitHub App on " + repository, jwt);
        }
        var name = repository.substring(repository.indexOf('/') + 1);
        var created = http.send(
                "POST",
                "/app/installations/" + installation.body().path("id").asLong() + "/access_tokens",
                jwt,
                Map.of("repositories", List.of(name), "permissions", PERMISSIONS));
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
