package dev.asf.platform.github;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The REST calls to the platform, and what their failures mean: refused for good, or worth repeating. */
public final class GitHubHttp {

    public record Response(int status, JsonNode body, HttpResponse<String> raw) {

        public boolean ok() {
            return status >= 200 && status < 300;
        }
    }

    private static final int MAX_CACHED = 1_000;

    private record Cached(String etag, JsonNode body) {}

    private final String apiUrl;
    private final String userAgent;
    private final HttpClient client;
    private final JsonMapper json;
    private final Duration timeout;
    /**
     * The last answer of each URL that sends an ETag. An answer with 304 does not count against the rate limit of
     * the installation. Kept in memory, with the newest at the end, and never more than {@value #MAX_CACHED}.
     */
    private final java.util.Map<String, Cached> cache = new java.util.LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<String, Cached> eldest) {
            return size() > MAX_CACHED;
        }
    };

    public GitHubHttp(String apiUrl, HttpClient client, JsonMapper json, Duration timeout, String userAgent) {
        this.apiUrl = apiUrl.replaceAll("/+$", "");
        this.userAgent = userAgent;
        this.client = client;
        this.json = json;
        this.timeout = timeout;
    }

    /** Sends the request and returns the answer whatever its status; I/O failures are transient. */
    public Response send(String method, String path, String bearer, Object body) {
        return send(method, apiUrl + path, path, bearer, body);
    }

    private Response post(String url, String path, String bearer, Object body) {
        return send("POST", url, path, bearer, body);
    }

    private Response send(String method, String url, String path, String bearer, Object body) {
        var builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(timeout)
                .header("Authorization", "Bearer " + bearer)
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", userAgent);
        Cached cached = null;
        if ("GET".equals(method)) {
            synchronized (cache) {
                cached = cache.get(path);
            }
            if (cached != null) {
                builder.header("If-None-Match", cached.etag());
            }
        }
        if (body == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        }
        try {
            var raw = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            if (raw.statusCode() == 304 && cached != null) {
                return new Response(200, cached.body(), raw);
            }
            var text = raw.body();
            JsonNode node = null;
            if (text != null && !text.isBlank()) {
                try {
                    node = json.readTree(text);
                } catch (RuntimeException _) {
                    node = null;
                }
            }
            if ("GET".equals(method) && raw.statusCode() == 200 && node != null) {
                var etag = raw.headers().firstValue("etag");
                if (etag.isPresent()) {
                    synchronized (cache) {
                        cache.put(path, new Cached(etag.get(), node));
                    }
                }
            }
            return new Response(raw.statusCode(), node, raw);
        } catch (IOException e) {
            throw new GitHubUnavailable(
                    "GitHub did not answer " + method + " " + path + ": " + e.getClass().getSimpleName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for GitHub", e);
        }
    }

    /**
     * A query or mutation of GraphQL, and its {@code data}. GraphQL answers most failures with status 200 and a
     * list of errors: they mean the same as the failures of REST.
     */
    public JsonNode graphql(String token, String query, java.util.Map<String, ?> variables, String what) {
        var response = post(graphqlUrl(), "/graphql", token, java.util.Map.of("query", query, "variables", variables));
        if (!response.ok() || response.body() == null) {
            throw failure(response, what, token);
        }
        var errors = response.body().path("errors");
        if (errors.isArray() && !errors.isEmpty()) {
            var error = errors.get(0);
            var type = error.path("type").asString("");
            var message = error.path("message").asString("");
            var text = "GitHub could not " + what + ": " + Redaction.summary(message, token, 1);
            var lower = message.toLowerCase(java.util.Locale.ROOT);
            if (type.equals("RATE_LIMITED") || lower.contains("rate limit") || lower.contains("timeout")
                    || lower.startsWith("something went wrong")) {
                throw new GitHubUnavailable(text);
            }
            throw new GitHubRefused(switch (type) {
                case "NOT_FOUND" -> 404;
                case "FORBIDDEN", "INSUFFICIENT_SCOPES" -> 403;
                default -> 422;
            }, text);
        }
        return response.body().path("data");
    }

    /** {@code /graphql} beside the REST API; on GitHub Enterprise Server {@code /api/graphql} beside {@code /api/v3}. */
    String graphqlUrl() {
        return apiUrl.endsWith("/api/v3")
                ? apiUrl.substring(0, apiUrl.length() - "v3".length()) + "graphql"
                : apiUrl + "/graphql";
    }

    /**
     * What a failed answer means. 5xx and rate limits may pass when repeated; the others will not. {@code what}
     * says what was attempted, in words for people; {@code token} is removed from every message.
     */
    public RuntimeException failure(Response response, String what, String token) {
        var detail = response.body() != null && response.body().path("message").isString()
                ? ": " + Redaction.summary(response.body().path("message").asString(), token, 1)
                : "";
        if (rateLimited(response) || response.status() >= 500 || response.status() == 408) {
            return new GitHubUnavailable(
                    "GitHub could not " + what + " (HTTP " + response.status() + ")" + detail);
        }
        return new GitHubRefused(response.status(), switch (response.status()) {
            case 401 -> "GitHub refused the credentials when asked to " + what + detail;
            case 403 -> "GitHub does not allow to " + what + detail;
            case 404 -> "GitHub does not know what is needed to " + what
                    + " (the repository does not exist, or the GitHub App is not installed on it)" + detail;
            case 422 -> "GitHub rejected the request to " + what + detail;
            default -> "GitHub answered HTTP " + response.status() + " when asked to " + what + detail;
        });
    }

    /**
     * The text behind {@code url}, which the platform answered with a redirect to a signed address of another
     * host. The credential is not sent there.
     */
    public String getText(String url) {
        var request = HttpRequest.newBuilder(URI.create(url))
                .timeout(timeout)
                .header("User-Agent", userAgent)
                .GET()
                .build();
        try {
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return null;
            }
            return response.body();
        } catch (IOException e) {
            throw new GitHubUnavailable("The log of a check could not be read: " + e.getClass().getSimpleName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for GitHub", e);
        }
    }

    public static boolean rateLimited(Response response) {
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
