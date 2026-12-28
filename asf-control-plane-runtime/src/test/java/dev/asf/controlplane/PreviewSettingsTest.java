package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.Severity;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.quality.core.domain.model.EndToEndRule;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class PreviewSettingsTest {

    private static final String PREFIX = "asf.sandbox.repositories.shop.";

    private final MockEnvironment environment = new MockEnvironment()
            .withProperty(PREFIX + "url", "/r/shop")
            .withProperty(PREFIX + "preview.start[0]", "java")
            .withProperty(PREFIX + "preview.start[1]", "App.java")
            .withProperty(PREFIX + "preview.port", "8080")
            .withProperty(PREFIX + "preview.ready", "/health")
            .withProperty("asf.sandbox.repositories.bare.url", "/r/bare");

    @Test
    void readsAnApplicationWithTheDefaults() {
        var settings = PreviewSettings.read(environment);

        assertThat(settings.application("shop")).contains(new PreviewSettings.Application(
                List.of(), List.of("java", "App.java"), 8080, "/health", Duration.ofMinutes(2)));
        assertThat(settings.application("bare")).isEmpty();
        assertThat(settings.of("shop")).isEmpty();
    }

    @Test
    void readsTheTestsOfAnApplication() {
        environment.setProperty(PREFIX + "preview.build[0]", "make");
        environment.setProperty(PREFIX + "preview.start-timeout", "5m");
        environment.setProperty(PREFIX + "end-to-end.command[0]", "npm");

        assertThat(PreviewSettings.read(environment).of("shop")).contains(new EndToEndRule(
                List.of("make"), List.of("java", "App.java"), 8080, "/health", Duration.ofMinutes(5),
                List.of("npm")));
    }

    @Test
    void stopsOnAWrongSettingAndNamesTheRepositoryAndTheSetting() {
        refused("preview.build[0]", " ", "preview.build");
        refused("preview.start[0]", "", "preview.start");
        refused("preview.port", "0", "preview.port");
        refused("preview.port", "65536", "preview.port");
        refused("preview.port", "web", "preview");
        refused("preview.ready", "health", "preview.ready");
        refused("preview.ready", "/a b", "preview.ready");
        refused("preview.start-timeout", "6m", "preview.start-timeout");
        refused("preview.start-timeout", "0s", "preview.start-timeout");
        refused("end-to-end.command[0]", " ", "end-to-end.command");
    }

    @Test
    void stopsOnTestsWithoutAnApplication() {
        var bare = new MockEnvironment()
                .withProperty(PREFIX + "url", "/r/shop")
                .withProperty(PREFIX + "end-to-end.command[0]", "npm");

        assertThatThrownBy(() -> PreviewSettings.read(bare))
                .hasMessageContaining("shop")
                .hasMessageContaining("end-to-end")
                .hasMessageContaining("preview");
    }

    @Test
    void doesNotStartWhenNewWorkAsksForTestsThatARepositoryCannotRun() {
        environment.setProperty(PREFIX + "end-to-end.command[0]", "npm");
        var settings = PreviewSettings.read(environment);
        var workflow = new CompiledWorkflow("simple", "2.1.0", List.of(
                new CompiledWorkflow.Stage("implement", "coder"),
                new CompiledWorkflow.Stage("test", "tester", new CompiledWorkflow.Rework("implement", 3), null,
                        new CompiledWorkflow.Exit(Set.of(QualityCheck.END_TO_END), Severity.HIGH, null))));

        assertThatThrownBy(() -> settings.requireTested(workflow, List.of("shop", "bare")))
                .hasMessageContaining("[bare]")
                .hasMessageContaining("[test]");
        settings.requireTested(workflow, List.of("shop"));
    }

    private void refused(String setting, String value, String named) {
        var before = environment.getProperty(PREFIX + setting);
        environment.setProperty(PREFIX + setting, value);
        assertThatThrownBy(() -> PreviewSettings.read(environment))
                .as(setting + "=" + value)
                .hasMessageContaining("shop")
                .hasMessageContaining(named);
        var reset = before != null
                ? before
                : setting.startsWith("preview.build") || setting.startsWith("end-to-end") ? "x" : null;
        if (reset != null) {
            environment.setProperty(PREFIX + setting, reset);
        } else {
            environment.setProperty(PREFIX + setting, "2m");
        }
    }
}
