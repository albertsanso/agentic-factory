package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.workmanagement.core.domain.model.CampaignLimits;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class CampaignSettingsTest {

    private static final Map<String, String> VALID = Map.of(
            "interval", "15s",
            "search-interval", "2s",
            "search-parallelism", "2",
            "search-lease", "15m",
            "search-retry-delay", "1m",
            "default-max-open-per-project", "3",
            "default-max-open", "10",
            "default-max-failed-percent", "30");

    private static MockEnvironment environment() {
        var environment = new MockEnvironment();
        VALID.forEach((name, value) -> environment.setProperty("asf.campaigns." + name, value));
        return environment;
    }

    @Test
    void readsTheSettings() {
        var settings = CampaignSettings.read(environment());

        assertThat(settings.defaultLimits()).isEqualTo(new CampaignLimits(3, 10, 30));
        assertThat(settings.searchParallelism()).isEqualTo(2);
    }

    @Test
    void stopsTheStartOnAnImpossibleValueAndNamesTheSetting() {
        var impossible = Map.of(
                "interval", "0s",
                "search-interval", "-1s",
                "search-parallelism", "0",
                "search-lease", "5m",
                "search-retry-delay", "0s",
                "default-max-open-per-project", "0",
                "default-max-open", "0",
                "default-max-failed-percent", "101");

        impossible.forEach((name, value) -> {
            var environment = environment();
            environment.setProperty("asf.campaigns." + name, value);
            assertThatThrownBy(() -> CampaignSettings.read(environment))
                    .as(name)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining(name.startsWith("default-max") ? "default-max" : name);
        });
    }
}
