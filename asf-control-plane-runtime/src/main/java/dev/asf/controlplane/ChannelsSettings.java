package dev.asf.controlplane;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;

/**
 * The settings of chat. {@code slack} is empty without token files: then nothing is kept and nothing connects. No message
 * holds what a token file holds.
 */
record ChannelsSettings(Optional<Slack> slack, Duration reminder, String publicUrl) {

    record Slack(String botToken, String appToken, URI apiUrl) {

        @Override
        public String toString() {
            return "Slack[apiUrl=" + apiUrl + "]";
        }
    }

    private static final Duration SHORTEST_REMINDER = Duration.ofMinutes(1);

    static ChannelsSettings read(
            String botTokenFile,
            String appTokenFile,
            String apiUrl,
            Duration reminder,
            String publicUrl,
            String portalDir) {
        if (botTokenFile.isBlank() && appTokenFile.isBlank()) {
            return new ChannelsSettings(Optional.empty(), reminder, publicUrl);
        }
        if (botTokenFile.isBlank()) {
            throw missing("ASF_SLACK_BOT_TOKEN_FILE", "ASF_SLACK_APP_TOKEN_FILE is set");
        }
        if (appTokenFile.isBlank()) {
            throw missing("ASF_SLACK_APP_TOKEN_FILE", "ASF_SLACK_BOT_TOKEN_FILE is set");
        }
        if (publicUrl.isBlank()) {
            throw missing("ASF_PUBLIC_URL", "Slack is set up and every message leads to the portal");
        }
        if (portalDir.isBlank()) {
            throw missing("ASF_PORTAL_DIR", "Slack is set up and every message leads to the portal");
        }
        if (reminder.compareTo(SHORTEST_REMINDER) < 0) {
            throw new IllegalStateException("ASF_GATE_REMINDER must be at least 1 minute: " + reminder);
        }
        var bot = token("ASF_SLACK_BOT_TOKEN_FILE", botTokenFile, "xoxb-");
        var app = token("ASF_SLACK_APP_TOKEN_FILE", appTokenFile, "xapp-");
        return new ChannelsSettings(Optional.of(new Slack(bot, app, apiUrl(apiUrl))), reminder, publicUrl);
    }

    private static IllegalStateException missing(String setting, String why) {
        return new IllegalStateException(setting + " is missing, but " + why);
    }

    private static String token(String setting, String file, String prefix) {
        String token;
        try {
            token = Files.readString(Path.of(file)).strip();
        } catch (IOException e) {
            throw new IllegalStateException(setting + " cannot be read: " + file, e);
        }
        if (!token.startsWith(prefix) || token.chars().anyMatch(c -> c <= ' ' || c > '~')) {
            throw new IllegalStateException(setting + " does not hold a token that starts with " + prefix + ": " + file);
        }
        return token;
    }

    /** Slack's own address, or one on this machine, for tests: the tokens go nowhere else. */
    private static URI apiUrl(String value) {
        URI url;
        try {
            url = new URI(value.endsWith("/") ? value : value + "/");
        } catch (URISyntaxException e) {
            throw new IllegalStateException("ASF_SLACK_API_URL is no URL: " + value, e);
        }
        var host = url.getHost() == null ? "" : url.getHost().toLowerCase(Locale.ROOT);
        var local = host.equals("localhost") || host.equals("127.0.0.1") || host.equals("[::1]");
        var slack = host.equals("slack.com") && "https".equals(url.getScheme());
        if (!slack && !(local && ("http".equals(url.getScheme()) || "https".equals(url.getScheme())))) {
            throw new IllegalStateException(
                    "ASF_SLACK_API_URL must be https://slack.com/api/ or an address on this machine: " + value);
        }
        return url;
    }
}
