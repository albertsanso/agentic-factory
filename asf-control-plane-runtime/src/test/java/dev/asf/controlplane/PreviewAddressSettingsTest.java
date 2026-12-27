package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PreviewAddressSettingsTest {

    private static final WorkItemId WORK = new WorkItemId(new UUID(0, 1));

    @Test
    void hasADefaultOnOneMachine() {
        for (var portal : List.of("", "http://localhost:8080", "http://127.0.0.1:8080")) {
            assertThat(PreviewAddressSettings.read("", 8085, portal).of(WORK))
                    .contains("http://p-" + WORK + ".preview.localhost:8085");
        }
    }

    @Test
    void hasNoneOtherwise() {
        assertThat(PreviewAddressSettings.read("", 8085, "https://factory.example.com").of(WORK)).isEmpty();
    }

    @Test
    void refusesAPatternWithoutAPlaceForTheWorkItem() {
        for (var url : List.of(
                "https://preview.example.net", "https://a.*.example.net", "https://*.example.net/path", "*.example.net")) {
            assertThatThrownBy(() -> PreviewAddressSettings.read(url, 8085, ""))
                    .as(url)
                    .hasMessageContaining("ASF_PREVIEW_URL");
        }
    }

    @Test
    void refusesHostsThatAreOneAnothersParentAndNamesBothSettings() {
        for (var pair : List.of(
                List.of("https://*.example.com", "https://example.com"),
                List.of("https://*.preview.factory.example.com", "https://factory.example.com"),
                List.of("https://*.example.com", "https://factory.example.com"))) {
            assertThatThrownBy(() -> PreviewAddressSettings.read(pair.get(0), 8085, pair.get(1)))
                    .as(pair.toString())
                    .hasMessageContaining("ASF_PREVIEW_URL")
                    .hasMessageContaining("ASF_PUBLIC_URL");
        }
    }

    @Test
    void warnsAboutASharedDomainAndAcceptsASeparateOne() {
        var shared = PreviewAddressSettings.read("https://*.preview.example.com", 8085, "https://factory.example.com");
        var apart = PreviewAddressSettings.read("https://*.preview.example.net", 8085, "https://factory.example.com");

        assertThat(shared.warning()).hasValueSatisfying(w -> assertThat(w).contains("share a domain"));
        assertThat(apart.warning()).isEmpty();
        assertThat(apart.of(WORK)).contains("https://p-" + WORK + ".preview.example.net");
    }
}
