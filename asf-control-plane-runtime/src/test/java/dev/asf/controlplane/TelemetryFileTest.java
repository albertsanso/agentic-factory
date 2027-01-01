package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.operations.core.domain.model.Signal;
import dev.asf.operations.core.domain.model.Worse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

class TelemetryFileTest {

    private static final String PREFIX = "asf.sandbox.repositories.shop.telemetry.";

    private final DeliveryTargets delivery = name -> Optional.of(new DeliveryTarget(
            "acme/" + name, "main", List.of(), false, false, "v", name.equals("shop") ? "production" : null));

    private static Map<String, Object> valid() {
        var settings = new TreeMap<String, Object>();
        settings.put(PREFIX + "window", "10m");
        settings.put(PREFIX + "signals[0].name", "errors");
        settings.put(PREFIX + "signals[0].query", "rate(x[5m])");
        settings.put(PREFIX + "signals[0].worse", "higher");
        settings.put(PREFIX + "signals[0].by", "50%");
        return settings;
    }

    /** As the application reads them, through the binder. */
    private dev.asf.operations.core.domain.port.TelemetryTargets read(Map<String, Object> settings) {
        var environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test", settings));
        return TelemetryFile.targets(DeliveryConfiguration.RepositoryFile.read(environment), delivery);
    }

    @Test
    void readsTheSignalsOfARepository() {
        var found = read(valid()).find("shop").orElseThrow();

        assertThat(found.window()).isEqualTo(Duration.ofMinutes(10));
        assertThat(found.settle()).isEqualTo(Duration.ofMinutes(5));
        assertThat(found.signals()).containsExactly(new Signal("errors", "rate(x[5m])", Worse.HIGHER, 0.5, 0));
    }

    @Test
    void eachWrongSettingStopsTheStartAndIsNamed() {
        Map.of(
                        "window", "10 minutes",
                        "settle", "7h",
                        "signals[0].name", "Errors!",
                        "signals[0].query", " ",
                        "signals[0].worse", "up",
                        "signals[0].by", "0.5",
                        "signals[0].floor", "low",
                        "signals[0].colour", "red")
                .forEach((key, value) -> {
                    var settings = valid();
                    settings.put(PREFIX + key, value);
                    assertThatThrownBy(() -> read(settings))
                            .isInstanceOf(IllegalStateException.class)
                            .hasMessageContaining(PREFIX.replace("telemetry.", "telemetry"))
                            .hasMessageContaining(key.substring(key.indexOf(']') + 1).replace(".", ""));
                });
    }

    @Test
    void telemetryNeedsAProductionEnvironment() {
        var settings = new TreeMap<String, Object>();
        valid().forEach((key, value) -> settings.put(key.replace(".shop.", ".docs."), value));

        assertThatThrownBy(() -> read(settings)).hasMessageContaining("releases.production");
    }
}
