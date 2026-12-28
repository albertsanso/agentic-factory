package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The starts that must fail, and the one without Slack. */
class ChannelsSettingsTest {

    private static final String SLACK = "https://slack.com/api/";
    private static final Duration DAY = Duration.ofHours(24);

    @TempDir
    Path directory;

    private String file(String name, String content) throws IOException {
        return Files.writeString(directory.resolve(name), content).toString();
    }

    private String bot() throws IOException {
        return file("bot", "xoxb-secret-bot\n");
    }

    private String app() throws IOException {
        return file("app", "xapp-secret-app\n");
    }

    @Test
    void withoutTokenFilesThereIsNoSlackAndNothingElseIsNeeded() {
        var settings = ChannelsSettings.read("", "", "nonsense", Duration.ZERO, "", "");

        assertThat(settings.slack()).isEmpty();
    }

    @Test
    void readsTheTokensAndShowsThemNowhere() throws IOException {
        var settings = ChannelsSettings.read(bot(), app(), SLACK, DAY, "https://factory.example", "/portal");

        var slack = settings.slack().orElseThrow();
        assertThat(slack.botToken()).isEqualTo("xoxb-secret-bot");
        assertThat(slack.appToken()).isEqualTo("xapp-secret-app");
        assertThat(settings.toString()).doesNotContain("secret");
    }

    @Test
    void namesTheSettingThatIsMissing() throws IOException {
        var bot = bot();
        var app = app();

        rejects(bot, "", SLACK, DAY, "https://f", "/p", "ASF_SLACK_APP_TOKEN_FILE");
        rejects("", app, SLACK, DAY, "https://f", "/p", "ASF_SLACK_BOT_TOKEN_FILE");
        rejects(bot, app, SLACK, DAY, "", "/p", "ASF_PUBLIC_URL");
        rejects(bot, app, SLACK, DAY, "https://f", "", "ASF_PORTAL_DIR");
        rejects(bot, app, SLACK, Duration.ofSeconds(59), "https://f", "/p", "ASF_GATE_REMINDER");
        rejects(directory.resolve("none").toString(), app, SLACK, DAY, "https://f", "/p", "ASF_SLACK_BOT_TOKEN_FILE");
    }

    @ParameterizedTest
    @CsvSource({"xapp-secret", "secret", "''", "'xoxb-secret words'"})
    void refusesAFileWithoutABotTokenAndDoesNotRepeatIt(String content) throws IOException {
        var bot = file("wrong", content);
        var app = app();

        assertThatThrownBy(() -> ChannelsSettings.read(bot, app, SLACK, DAY, "https://f", "/p"))
                .hasMessageContaining("ASF_SLACK_BOT_TOKEN_FILE")
                .hasMessageNotContaining("secret");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "http://slack.com/api/", "https://evil.example/api/", "https://slack.com.evil.example/api/", "file:///tmp", "::"
    })
    void sendsTheTokensToSlackOrToThisMachineOnly(String url) throws IOException {
        rejects(bot(), app(), url, DAY, "https://f", "/p", "ASF_SLACK_API_URL");
    }

    @Test
    void acceptsAnAddressOnThisMachine() throws IOException {
        var settings =
                ChannelsSettings.read(bot(), app(), "http://127.0.0.1:8099/api", DAY, "http://localhost", "/p");

        assertThat(settings.slack().orElseThrow().apiUrl()).hasToString("http://127.0.0.1:8099/api/");
    }

    private void rejects(
            String bot, String app, String url, Duration reminder, String publicUrl, String portal, String setting) {
        assertThatThrownBy(() -> ChannelsSettings.read(bot, app, url, reminder, publicUrl, portal))
                .hasMessageContaining(setting);
    }
}
