package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.operations.core.domain.model.TelemetrySettings;
import dev.asf.operations.core.domain.port.TelemetryTargets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TelemetryServerSettingTest {

    private static TelemetryTargets targets(boolean checked) {
        return new TelemetryTargets() {
            @Override
            public Optional<TelemetrySettings> find(String repository) {
                return checked
                        ? Optional.of(new TelemetrySettings(Duration.ofMinutes(1), Duration.ZERO, List.of()))
                        : Optional.empty();
            }

            @Override
            public Set<String> repositories() {
                return Set.of("shop");
            }
        };
    }

    private final OperationsConfiguration configuration = new OperationsConfiguration();

    @Test
    void theServerIsNeededOnlyForARepositoryWithSignals() {
        assertThat(configuration.telemetry(targets(false), "", "")).isNotNull();
        assertThatThrownBy(() -> configuration.telemetry(targets(true), "", ""))
                .hasMessageContaining("'shop'")
                .hasMessageContaining("ASF_TELEMETRY_URL");
    }

    @Test
    void aServerSettingThatIsWrongStopsTheStartAndIsNamed() {
        assertThatThrownBy(() -> configuration.telemetry(targets(true), "file:///etc", ""))
                .hasMessageContaining("ASF_TELEMETRY_URL");
        assertThatThrownBy(() -> configuration.telemetry(targets(true), "http://localhost:9090", "/no/such/token"))
                .hasMessageContaining("ASF_TELEMETRY_TOKEN_FILE");
    }
}
