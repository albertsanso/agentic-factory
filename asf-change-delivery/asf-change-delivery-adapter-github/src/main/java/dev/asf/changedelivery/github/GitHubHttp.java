package dev.asf.changedelivery.github;

import dev.asf.changedelivery.core.DeliveryRefused;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The REST calls to the platform, and what their failures mean: refused for good, or worth repeating. */
final class GitHubHttp {

    record Response(int status, JsonNode body, HttpResponse<String> raw) {

        boolean ok() {
            return status >= 200 && status < 300;
        }
    }

    private final String apiUrl;
    private final HttpClient client;
    private final JsonMapper json;
    private final Duration timeout;

    GitHubHttp(String apiUrl, HttpClient client, JsonMapper json, Duration timeout) {
        this.apiUrl = apiUrl.replaceAll("/+$", "");
        this.client = client;
        this.json = json;
        this.timeout = timeout;
    }

    /** Sends the request and returns the answer whatever its status; I/O failures are transient. */
    Response send(String method, String path, String bearer, Object body) {
        var builder = HttpRequest.newBuilder(URI.create(apiUrl + path))
                .timeout(timeout)
                .header("Authorization", "Bearer " + bearer)
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "asf-change-delivery");
        if (body == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        }
        try {
            var raw = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            var text = raw.body();
            JsonNode node = null;
            if (text != null && !text.isBlank()) {
                try {
                    node = json.readTree(text);
                } catch (RuntimeException _) {
                    node = null;
                }
            }
            return new Response(raw.statusCode(), node, raw);
        } catch (IOException e) {
            throw new TransientDeliveryException(
                    "GitHub did not answer " + method + " " + path + ": " + e.getClass().getSimpleName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for GitHub", e);
        }
    }

    /**
     * What a failed answer means. 5xx and rate limits may pass when repeated; the others will not. {@code what}
     * says what was attempted, in words for people; {@code token} is removed from every message.
     */
    RuntimeException failure(Response response, String what, String token) {
        var detail = response.body() != null && response.body().path("message").isString()
                ? ": " + Redaction.summary(response.body().path("message").asString(), token, 1)
                : "";
        if (rateLimited(response) || response.status() >= 500 || response.status() == 408) {
            return new TransientDeliveryException(
                    "GitHub could not " + what + " (HTTP " + response.status() + ")" + detail);
        }
        return new DeliveryRefused(switch (response.status()) {
            case 401 -> "GitHub refused the credentials when asked to " + what + detail;
            case 403 -> "GitHub does not allow to " + what + detail;
            case 404 -> "GitHub does not know what is needed to " + what
                    + " (the repository does not exist, or the GitHub App is not installed on it)" + detail;
            case 422 -> "GitHub rejected the request to " + what + detail;
            default -> "GitHub answered HTTP " + response.status() + " when asked to " + what + detail;
        });
    }

    private static boolean rateLimited(Response response) {
        var headers = response.raw().headers();
        if (response.status() == 429) {
            return true;
        }
        if (response.status() == 403) {
            if (headers.firstValue("x-ratelimit-remaining").filter("0"::equals).isPresent()
                    || headers.firstValue("retry-after").isPresent()) {
                return true;
            }
            return response.body() != null
                    && response.body().path("message").asString("").toLowerCase().contains("rate limit");
        }
        return false;
    }
}
