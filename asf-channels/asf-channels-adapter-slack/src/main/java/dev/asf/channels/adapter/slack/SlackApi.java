package dev.asf.channels.adapter.slack;

import dev.asf.channels.core.ChatFailure;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The calls of the Web API of Slack that the factory needs. No failure and no log line holds a token, or what Slack
 * answered beyond its error code.
 */
public class SlackApi {

    /** Errors that a retry does not change. */
    private static final Set<String> PERMANENT = Set.of(
            "channel_not_found", "user_not_found", "account_inactive", "user_disabled", "is_archived", "cannot_dm_bot",
            "message_not_found", "cant_update_message", "edit_window_closed", "msg_too_long", "invalid_blocks",
            "view_not_found", "not_found", "expired_trigger_id", "invalid_trigger_id", "exchanged_trigger_id");

    /** Errors that say that the token is no good: somebody has to act. */
    private static final Set<String> TOKEN = Set.of(
            "invalid_auth", "not_authed", "token_revoked", "token_expired", "missing_scope",
            "not_allowed_token_type", "org_login_required");

    private static final Duration TIMEOUT = Duration.ofSeconds(15);
    private static final Duration TOKEN_RETRY = Duration.ofMinutes(5);
    private static final Logger log = LoggerFactory.getLogger(SlackApi.class);

    private final URI base;
    private final String botToken;
    private final String appToken;
    private final HttpClient http;
    private final JsonMapper json = new JsonMapper();

    /** {@code base} ends with a slash, such as {@code https://slack.com/api/}. */
    public SlackApi(URI base, String botToken, String appToken) {
        this.base = Objects.requireNonNull(base);
        this.botToken = Objects.requireNonNull(botToken);
        this.appToken = Objects.requireNonNull(appToken);
        this.http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    }

    JsonMapper json() {
        return json;
    }

    HttpClient http() {
        return http;
    }

    /** The workspace of the bot token. */
    String team() {
        return call("auth.test", botToken, Map.of()).path("team_id").asString("");
    }

    /** The address of a new Socket Mode connection. */
    URI openConnection() {
        return URI.create(call("apps.connections.open", appToken, Map.of()).path("url").asString(""));
    }

    /** A call with the bot token; fails with a {@link ChatFailure}. */
    JsonNode call(String method, Object body) {
        return call(method, botToken, body);
    }

    private JsonNode call(String method, String token, Object body) {
        var request = HttpRequest.newBuilder(base.resolve(method))
                .timeout(TIMEOUT)
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body), StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw ChatFailure.temporary("Slack cannot be reached for " + method + ": " + e.getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ChatFailure.temporary("Interrupted during " + method);
        }
        if (response.statusCode() == 429) {
            var wait = response.headers().firstValue("Retry-After").map(SlackApi::seconds).orElse(null);
            throw ChatFailure.temporary("Slack limits " + method, wait);
        }
        if (response.statusCode() != 200) {
            throw ChatFailure.temporary("Slack answered " + method + " with status " + response.statusCode());
        }
        JsonNode answer;
        try {
            answer = json.readTree(response.body());
        } catch (JacksonException e) {
            throw ChatFailure.temporary("Slack answered " + method + " with no JSON");
        }
        if (answer.path("ok").asBoolean(false)) {
            return answer;
        }
        var error = answer.path("error").asString("unknown");
        // The code comes from outside and goes into logs: only the form that codes have.
        var code = error.matches("[a-z_]{1,64}") ? error : "unknown";
        var message = "Slack refused " + method + ": " + code;
        if (TOKEN.contains(code)) {
            log.error("{}. Check the tokens of the Slack app.", message);
            throw ChatFailure.temporary(message, TOKEN_RETRY);
        }
        throw PERMANENT.contains(code) ? ChatFailure.permanent(message) : ChatFailure.temporary(message);
    }

    private static Duration seconds(String value) {
        try {
            return Duration.ofSeconds(Math.max(1, Long.parseLong(value.strip())));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
