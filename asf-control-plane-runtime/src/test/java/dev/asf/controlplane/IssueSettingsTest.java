package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.issuetracking.core.domain.model.TrackedRepository;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class IssueSettingsTest {

    private static IssueSettings read(Map<String, Map<String, String>> repositories) {
        return IssueSettings.read(repositories, "https://factory.example", "portal/dist");
    }

    @Test
    void readsALabelWithTheDefaultLimit() {
        var settings = read(Map.of(
                "demo", Map.of("github", "acme/demo", "issues.label", "factory"),
                "other", Map.of("github", "acme/other", "issues.label", "factory", "issues.max-open", "2")));

        assertThat(settings.repositories())
                .containsExactly(
                        new TrackedRepository("demo", "acme/demo", "factory", 5),
                        new TrackedRepository("other", "acme/other", "factory", 2));
    }

    @Test
    void withoutTheSettingThereIsNothingToAskForAndNoAddressIsNeeded() {
        var settings = IssueSettings.read(Map.of("demo", Map.of("github", "acme/demo")), "", "");

        assertThat(settings.repositories()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "issues.label=factory | needs github",
        "github=a/b,issues.max-open=2 | issues.label",
        "github=a/b,issues.label=f,issues.max-open=0 | at least 1",
        "github=a/b,issues.label=f,issues.max-open=x | must be a number",
        "github=a/b,issues.label=f,issues.extra=1 | label and max-open"
    })
    void namesEachMistake(String settings, String problem) {
        var parsed = java.util.Arrays.stream(settings.split(","))
                .map(entry -> entry.strip().split("=", 2))
                .collect(java.util.stream.Collectors.toMap(entry -> entry[0], entry -> entry[1]));

        assertThatThrownBy(() -> read(Map.of("demo", parsed)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'demo'")
                .hasMessageContaining(problem);
    }

    @Test
    void needsTheAddressOfThePortal() {
        var repositories = Map.of("demo", Map.of("github", "a/b", "issues.label", "f"));

        assertThatThrownBy(() -> IssueSettings.read(repositories, "", "dist")).hasMessageContaining("ASF_PUBLIC_URL");
        assertThatThrownBy(() -> IssueSettings.read(repositories, "https://f", ""))
                .hasMessageContaining("ASF_PORTAL_DIR");
    }

    @Test
    void oneLabelOfOneRepositoryOnGitHubStartsWorkForOneRepositoryOnly() {
        assertThatThrownBy(() -> read(Map.of(
                        "a", Map.of("github", "acme/demo", "issues.label", "factory"),
                        "b", Map.of("github", "Acme/Demo", "issues.label", "Factory"))))
                .hasMessageContaining("'a'")
                .hasMessageContaining("'b'");
    }
}
